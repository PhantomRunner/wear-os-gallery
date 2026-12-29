package com.pixelwatchgallery.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pixelwatchgallery.shared.update.UpdatePhase
import com.pixelwatchgallery.shared.update.UpdateState
import com.pixelwatchgallery.shared.update.actionable
import com.pixelwatchgallery.shared.update.updateActionLabel
import com.pixelwatchgallery.shared.update.updateErrorText

@Composable
internal fun SettingsButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).testTag("settings")) {
        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
    }
}

/** The one place that always answers "is there anything newer?"; the header speaks up only when there is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(
    version: String,
    update: UpdateState,
    busy: Boolean,
    onCheck: () -> Unit,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    // A known release has its own next step; without one there is only checking again.
    val found = update.version != null
    val running = update.phase in setOf(UpdatePhase.CHECKING, UpdatePhase.DOWNLOADING, UpdatePhase.INSTALLING)
    val status = when {
        update.phase == UpdatePhase.CHECKING -> stringResource(R.string.checking_updates)
        update.error != null -> stringResource(if (found) updateErrorText(update.error!!) else R.string.check_failed)
        update.phase == UpdatePhase.CURRENT -> stringResource(R.string.up_to_date)
        found -> stringResource(R.string.update_found, update.version.orEmpty())
        else -> null
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.settings), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.installed_version, version), style = MaterialTheme.typography.bodyLarge)
            status?.let {
                Text(it, Modifier.testTag("update-status").semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (update.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (running) update.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
                ?: LinearProgressIndicator(Modifier.fillMaxWidth())
            // Installing restarts the app, so it waits for a running transfer to finish.
            Button(onClick = if (found && update.actionable) onUpdate else onCheck, enabled = !running && !(busy && found),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings-update-action")) {
                Text(if (running || (found && update.actionable)) {
                    if (update.phase == UpdatePhase.CHECKING) stringResource(R.string.check_updates) else updateActionLabel(update)
                } else stringResource(R.string.check_updates))
            }
            Text(stringResource(R.string.updates_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
