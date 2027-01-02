package com.spoolpainter.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** U40: asks before archiving. Both buttons are off while Spoolman is asked. */
@Composable
fun ArchiveSpoolDialog(
    inFlight: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Archive this spool?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This can't be undone from the app. You'll need to unarchive it in Spoolman.")
                Text(
                    text = "Its tags can still be used on another spool later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !inFlight,
                modifier = Modifier.testTag("archive-confirm"),
            ) { Text("Archive") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !inFlight) { Text("Cancel") } },
        modifier = Modifier.testTag("archive-dialog"),
    )
}
