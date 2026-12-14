package com.spoolpainter.app.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport

/** What the tag storage spot under "Refresh spool list" shows. */
internal enum class TagStoreCardMode { Nothing, InfoLine, Choice }

/**
 * U29 S10 (maintainer: "keep it hidden till we detect new spoolman with info
 * at the end that app supports this new feature"): the choice only once this
 * session's check says Spoolman 0.27+, or while native tags is picked (to
 * switch back after a downgrade), or while a switch is under way (its
 * dialogs live in the card). Otherwise the info line, or nothing while the
 * first check is still out, so the info line doesn't flash.
 */
internal fun tagStoreCardMode(
    support: NativeTagSupport,
    trusted: TagStore,
    switchState: TagStoreSwitchState,
    versionAnswered: Boolean,
): TagStoreCardMode = when {
    support is NativeTagSupport.Supported -> TagStoreCardMode.Choice
    trusted == TagStore.Native -> TagStoreCardMode.Choice
    switchState != TagStoreSwitchState.Idle -> TagStoreCardMode.Choice
    support is NativeTagSupport.Unknown && !versionAnswered -> TagStoreCardMode.Nothing
    else -> TagStoreCardMode.InfoLine
}

/**
 * U29: "Spoolman tag storage", its own card under "Refresh spool list"
 * (plan S12b), shown as [tagStoreCardMode] says. In the choice, "Spoolman
 * native tags" is greyed out only mid-switch on a server not known to be
 * 0.27+.
 */
@Composable
internal fun SettingsTagStoreSection(
    trusted: TagStore,
    support: NativeTagSupport,
    versionAnswered: Boolean,
    switchState: TagStoreSwitchState,
    urlSet: Boolean,
    onSelect: (TagStore) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    testTag: String,
) {
    when (tagStoreCardMode(support, trusted, switchState, versionAnswered)) {
        TagStoreCardMode.Nothing -> return
        TagStoreCardMode.InfoLine -> {
            TagStoreInfoLine(testTag)
            return
        }
        TagStoreCardMode.Choice -> Unit
    }
    val supported = support is NativeTagSupport.Supported
    val busy = switchState is TagStoreSwitchState.Working
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag(testTag),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = TagStoreSwitchText.TITLE,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            TagStore.entries.forEach { store ->
                val enabled = !busy && (store != TagStore.Native || supported || trusted == TagStore.Native)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = store == trusted,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { if (store != trusted) onSelect(store) },
                        )
                        .padding(vertical = 4.dp)
                        .testTag("$testTag-${store.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = store == trusted, onClick = null, enabled = enabled)
                    Text(
                        text = TagStoreSwitchText.optionLabel(store),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (enabled || store == trusted) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Text(
                text = TagStoreSwitchText.caption(support, trusted, urlSet),
                style = MaterialTheme.typography.bodySmall,
                // Red only when the picked option can't be used right now.
                color = if (!supported && trusted == TagStore.Native) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.testTag("$testTag-caption"),
            )
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.padding(4.dp), strokeWidth = 2.dp)
                    Text((switchState as TagStoreSwitchState.Working).label, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    when (switchState) {
        is TagStoreSwitchState.Confirm -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(TagStoreSwitchText.confirmTitle(switchState.plan.target)) },
            text = { ScrollingText(TagStoreSwitchText.confirmBody(switchState.plan)) },
            confirmButton = {
                TextButton(onClick = onConfirm, modifier = Modifier.testTag("$testTag-confirm")) { Text("Switch") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
            modifier = Modifier.testTag("$testTag-confirm-dialog"),
        )
        is TagStoreSwitchState.Done -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(TagStoreSwitchText.doneTitle(switchState.result)) },
            text = { ScrollingText(TagStoreSwitchText.doneBody(switchState.result)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
            modifier = Modifier.testTag("$testTag-done-dialog"),
        )
        else -> Unit
    }
}

/** Option B line with the main screen's info icon, in the card's spot. */
@Composable
private fun TagStoreInfoLine(testTag: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("$testTag-info"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = TagStoreSwitchText.INFO_LINE,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ScrollingText(text: String) {
    Text(text = text, modifier = Modifier.verticalScroll(rememberScrollState()))
}
