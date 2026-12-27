package com.pixelwatchgallery.wear

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.*
import com.pixelwatchgallery.shared.update.UpdateState
import com.pixelwatchgallery.shared.update.actionable
import com.pixelwatchgallery.shared.update.updateActionLabel
import com.pixelwatchgallery.shared.update.updateErrorText

/** Present only while there is an update to act on. */
@Composable
internal fun UpdateButton(state: UpdateState, onAction: () -> Unit) {
    if (!state.needsAttention) return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        state.error?.let {
            Text(stringResource(updateErrorText(it)), Modifier.padding(bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        FilledTonalButton(onClick = onAction, enabled = state.actionable,
            modifier = Modifier.heightIn(min = 48.dp).testTag("update-action")) {
            Text(updateActionLabel(state), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
        }
    }
}
