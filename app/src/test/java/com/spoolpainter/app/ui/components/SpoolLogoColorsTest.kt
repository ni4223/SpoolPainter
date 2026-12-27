package com.spoolpainter.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpoolLogoColorsTest {
    private val dark = Color(0xFF14140C)
    private val light = Color(0xFFFFFBEF)

    @Test
    fun `filament and waves use the picked colour`() {
        val red = Color(0xFFE72F1D)
        for (background in listOf(dark, light)) {
            val c = spoolLogoColors(red, background)
            assertEquals(red, c.base)
            assertEquals(red, c.waves)
        }
    }

    @Test
    fun `waves turn grey only when the filament matches the background`() {
        val black = Color(0xFF151515)
        val white = Color(0xFFF5F5F5)
        assertEquals(NEUTRAL_WAVES, spoolLogoColors(black, dark).waves)
        assertEquals(black, spoolLogoColors(black, light).waves)
        assertEquals(NEUTRAL_WAVES, spoolLogoColors(white, light).waves)
        assertEquals(white, spoolLogoColors(white, dark).waves)
    }

    @Test
    fun `winding lines stay visible on black and on white filament`() {
        val black = spoolLogoColors(Color.Black, dark)
        assertTrue(black.windingLine.luminance() > black.base.luminance())
        val white = spoolLogoColors(Color.White, dark)
        assertTrue(white.windingLine.luminance() < white.base.luminance())
    }

    @Test
    fun `ends follow the theme, not the filament`() {
        for (filament in listOf(Color.Black, Color.White, Color.Red)) {
            assertEquals(ENDS_ON_DARK, spoolLogoColors(filament, dark).ends)
            assertEquals(ENDS_ON_LIGHT, spoolLogoColors(filament, light).ends)
        }
    }
}
