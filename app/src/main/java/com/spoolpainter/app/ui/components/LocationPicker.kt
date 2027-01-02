package com.spoolpainter.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * U39: the spool's Spoolman location, picked like a brand ([BrandPicker]): the
 * locations already in use, with "Other" pinned for typing a new one. Whether
 * "Other" is open is [isCustom], not the text, so a location really named
 * "Other" can still be picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationPicker(
    location: String?,
    isCustom: Boolean,
    enabled: Boolean,
    locations: List<String>,
    onPick: (String) -> Unit,
    onOtherPick: () -> Unit,
    onType: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberLazyDropdownAnchor()
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        disabledTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        disabledBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .testTag("more-details-location"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExposedDropdownMenuBox(
            expanded = expanded && enabled,
            onExpandedChange = { if (enabled) expanded = !expanded },
            modifier = if (isCustom) Modifier.width(120.dp) else Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = if (isCustom) "Other" else location.orEmpty(),
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                singleLine = true,
                label = { Text("Location") },
                trailingIcon = if (enabled) {
                    { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }
                } else null,
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth()
                    .then(anchor.modifier),
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = colors,
                shape = RoundedCornerShape(20.dp),
            )
            if (enabled) {
                PinnedActionMenu(
                    expanded = expanded,
                    items = locations,
                    anchor = anchor,
                    onDismiss = { expanded = false },
                    onItemClick = {
                        expanded = false
                        onPick(it)
                    },
                    itemKey = { it },
                    itemContent = { Text(it) },
                    pinnedContent = {
                        PinnedOtherAction(label = "Other") {
                            expanded = false
                            onOtherPick()
                        }
                    },
                )
            }
        }

        if (isCustom) {
            OutlinedTextField(
                value = location.orEmpty(),
                onValueChange = onType,
                label = { Text("Custom") },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("more-details-location-custom"),
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = colors,
                shape = RoundedCornerShape(20.dp),
            )
        }
    }
}
