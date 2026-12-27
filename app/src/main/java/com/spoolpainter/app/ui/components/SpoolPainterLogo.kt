package com.spoolpainter.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/**
 * The spool logo and app name. The filament (wound and seen through the hole)
 * and the NFC waves take [filamentColor]; the ends don't (U37).
 */
@Composable
fun SpoolPainterLogo(
    filamentColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = spoolLogoColors(filamentColor, MaterialTheme.colorScheme.background)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The spacer mirrors the NFC waves' width so the spool's hole, not the
        // whole drawing, sits on the screen's centre line.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(modifier = Modifier.width(40.dp))
            Spacer(
                modifier = Modifier
                    .height(96.dp)
                    .aspectRatio(VIEW_WIDTH / VIEW_HEIGHT)
                    .semantics {
                        contentDescription = "SpoolPainter"
                        role = Role.Image
                    }
                    .drawWithCache {
                        val brushes = SpoolBrushes(colors)
                        onDrawBehind {
                            scale(size.width / VIEW_WIDTH, size.height / VIEW_HEIGHT, Offset.Zero) {
                                drawSpool(colors, brushes)
                            }
                        }
                    },
            )
        }
        Text(
            text = "Spool Painter",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

internal data class SpoolLogoColors(
    val base: Color,
    val shade: Color,
    val midShade: Color,
    val highlight: Color,
    val windingLine: Color,
    val waves: Color,
    val ends: SpoolEndColors,
)

/** The spool's two ends: flat matte plastic, never the filament colour. */
internal data class SpoolEndColors(
    val faceLight: Color,
    val faceDark: Color,
    val edge: Color,
    val edgeShade: Color,
)

internal fun spoolLogoColors(filament: Color, background: Color): SpoolLogoColors {
    // Near-black filament has no visible shading of its own, so it is lifted
    // slightly and its winding lines are drawn lighter instead of darker.
    val nearBlack = filament.luminance() < 0.05f
    return SpoolLogoColors(
        base = if (nearBlack) lerpRgb(filament, Color.White, 0.12f) else filament,
        shade = lerpRgb(filament, Color.Black, 0.55f),
        midShade = lerpRgb(filament, Color.Black, 0.18f),
        highlight = lerpRgb(filament, Color.White, if (nearBlack) 0.35f else 0.55f),
        windingLine = if (nearBlack) {
            lerpRgb(filament, Color.White, 0.30f)
        } else {
            lerpRgb(filament, Color.Black, 0.50f)
        },
        waves = if (contrast(filament, background) > MIN_WAVE_CONTRAST) filament else NEUTRAL_WAVES,
        ends = if (background.luminance() > 0.5f) ENDS_ON_LIGHT else ENDS_ON_DARK,
    )
}

/** Compose's own `lerp` mixes in Oklab, which shifts the shades' hue. */
private fun lerpRgb(from: Color, to: Color, t: Float) = Color(
    red = from.red + (to.red - from.red) * t,
    green = from.green + (to.green - from.green) * t,
    blue = from.blue + (to.blue - from.blue) * t,
)

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return max(la, lb) / min(la, lb)
}

private const val VIEW_WIDTH = 600f
private const val VIEW_HEIGHT = 341f
private const val MIN_WAVE_CONTRAST = 1.4f
internal val NEUTRAL_WAVES = Color(0xFF8F8C85)

internal val ENDS_ON_DARK = SpoolEndColors(
    faceLight = Color(0xFF54534F),
    faceDark = Color(0xFF474643),
    edge = Color(0xFF34332F),
    edgeShade = Color(0xFF2B2A27),
)

// Dark ends merge with black filament into one blob on a light background.
internal val ENDS_ON_LIGHT = SpoolEndColors(
    faceLight = Color(0xFFC2BFB7),
    faceDark = Color(0xFFB0ADA5),
    edge = Color(0xFF918E86),
    edgeShade = Color(0xFF7F7C75),
)
private val HOLE = Color(0xFF26262A)

private class SpoolBrushes(c: SpoolLogoColors) {
    val filament = Brush.horizontalGradient(
        0f to c.shade, 0.14f to c.base, 0.27f to c.highlight, 0.40f to c.base,
        0.72f to c.midShade, 1f to c.shade,
        startX = 82f, endX = 398f,
    )
    val endEdge = Brush.horizontalGradient(
        0f to c.ends.edgeShade, 0.35f to c.ends.edge, 1f to c.ends.edgeShade,
        startX = 50f, endX = 430f,
    )
    val endFace = Brush.horizontalGradient(
        0f to c.ends.faceLight, 1f to c.ends.faceDark,
        startX = 50f, endX = 430f,
    )
}

// All coordinates below are in the 600 x 341 drawing space.
private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

private object SpoolPaths {
    val windings = path("M82 90V236A158 46 0 0 0 398 236V90Z")
    val topShadow = path("M82 86A158 46 0 0 0 398 86V112A158 46 0 0 1 82 112Z")
    val holeFilament = path("M190 79a52 16 0 0 0 100 0a56 13 0 0 0 -100 0z")
    val bottomEdge = flangeEdge(BOTTOM_Y)
    val topEdge = flangeEdge(TOP_Y)
    private fun flangeEdge(y: Float) = path("M50 ${y}v16a190 60 0 0 0 380 0v-16z")
}

private const val TOP_Y = 74f
private const val BOTTOM_Y = 248f
private val WAVE_RADII = listOf(75f, 115f, 155f)

private fun DrawScope.drawSpool(c: SpoolLogoColors, b: SpoolBrushes) {
    drawPath(SpoolPaths.bottomEdge, b.endEdge)
    drawFlangeFace(BOTTOM_Y, b.endFace)
    drawOval(Color.Black, Offset(70f, 202f), Size(340f, 100f), alpha = 0.30f)

    clipPath(SpoolPaths.windings) {
        drawPath(SpoolPaths.windings, b.filament)
        for (y in 104..235 step 15) {
            drawWinding(y.toFloat(), c.windingLine.copy(alpha = 0.60f), 3f)
            drawWinding(y + 4f, Color.White.copy(alpha = 0.20f), 2.5f)
        }
        drawPath(SpoolPaths.topShadow, Color.Black, alpha = 0.28f)
    }

    drawPath(SpoolPaths.topEdge, b.endEdge)
    drawFlangeFace(TOP_Y, b.endFace)
    drawOval(HOLE, Offset(186f, 56f), Size(108f, 36f))
    drawPath(SpoolPaths.holeFilament, c.base)

    WAVE_RADII.forEach { r ->
        drawArc(
            color = c.waves,
            startAngle = -42f,
            sweepAngle = 84f,
            useCenter = false,
            topLeft = Offset(395f - r, 120f - r),
            size = Size(r * 2, r * 2),
            style = Stroke(width = 22f, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawFlangeFace(centerY: Float, brush: Brush) =
    drawOval(brush, Offset(50f, centerY - 60f), Size(380f, 120f))

private fun DrawScope.drawWinding(y: Float, color: Color, width: Float) = drawArc(
    color = color,
    startAngle = 0f,
    sweepAngle = 180f,
    useCenter = false,
    topLeft = Offset(82f, y - 46f),
    size = Size(316f, 92f),
    style = Stroke(width = width),
)

@Preview
@Composable
private fun SpoolPainterLogoPreview() {
    Column {
        listOf(darkColorScheme(), lightColorScheme()).forEach { scheme ->
            MaterialTheme(scheme) {
                Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                    listOf(0xFFE72F1D, 0xFFF5F5F5, 0xFF151515).forEach { SpoolPainterLogo(Color(it)) }
                }
            }
        }
    }
}
