package com.pixelwatchgallery.wear

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.*
import java.io.File

@Composable
internal fun SelectionGallery(
    photos: List<File>, position: WatchPosition, deletion: BatchDeletion,
    onGridPosition: (String?, Int) -> Unit, onDelete: (Set<String>) -> Unit,
    onResultHandled: () -> Unit, onDone: () -> Unit, onDensity: (Int) -> Unit = {}, initialId: String = ""
) {
    var selected by rememberSaveable { mutableStateOf(listOf(initialId).filter { it.isNotEmpty() }) }
    var pending by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var failed by rememberSaveable { mutableIntStateOf(0) }
    val ids = remember(photos) { photos.mapTo(LinkedHashSet<String>()) { it.nameWithoutExtension } }
    val reducedMotion = rememberReducedMotion()
    val selection = selected.toSet().intersect(ids)
    LaunchedEffect(ids) {
        selected = selection.toList()
        if (ids.isEmpty() && !deletion.running && deletion.result == null) onDone()
    }
    LaunchedEffect(deletion.result) {
        deletion.result?.let { result ->
            pending = null
            if (result.failures.isEmpty()) {
                onResultHandled(); onDone()
            } else {
                selected = result.failures.keys.intersect(ids).toList()
                failed = result.failures.size
                onResultHandled()
            }
        }
    }
    // The nav host handles ordinary Back/edge dismissal, returning to the grid underneath.
    BackHandler(enabled = deletion.running) {}
    Box(Modifier.fillMaxSize()) {
        GalleryGrid(photos, null, position, onGridPosition, onDensity = onDensity,
            onOpen = { photo ->
                val id = photo.nameWithoutExtension
                selected = (if (id in selection) selection - id else selection + id).toList()
            }, selectedIds = selection, enabled = !deletion.running && pending == null,
            headerAction = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (failed > 0) Text(pluralStringResource(R.plurals.batch_delete_failed, failed, failed),
                        color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("batch-delete-error"))
                    // One row, so every control is visible above the delete button without scrolling.
                    Row {
                        IconButton(enabled = !deletion.running && pending == null,
                            onClick = { selected = (if (selection == ids) emptySet() else ids).toList() },
                            modifier = Modifier.size(48.dp).testTag("select-all")) {
                            Icon(painterResource(R.drawable.ic_select_all),
                                stringResource(if (selection == ids) R.string.deselect_all else R.string.select_all), Modifier.size(24.dp),
                                if (selection == ids) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton(enabled = !deletion.running, onClick = onDone, modifier = Modifier.size(48.dp).testTag("cancel-selection")) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cancel_selection), Modifier.size(24.dp))
                        }
                    }
                }
            })
        // Stays at the bottom edge while the grid scrolls: no trip back to the header to finish.
        val motion = if (reducedMotion) 0 else 200
        // Keep the last count on the button while it slides away.
        var count by remember { mutableIntStateOf(selection.size) }
        SideEffect { if (selection.isNotEmpty()) count = selection.size }
        AnimatedVisibility(selection.isNotEmpty(), Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(motion)) { it } + fadeIn(tween(motion)),
            exit = slideOutVertically(tween(motion)) { it } + fadeOut(tween(motion))) {
            EdgeButton(enabled = selection.isNotEmpty() && !deletion.running && pending == null,
                onClick = { pending = selection.toList() }, buttonSize = EdgeButtonSize.Small,
                modifier = Modifier.testTag("delete-selected")) {
                Text(stringResource(R.string.delete_count, if (selection.isEmpty()) count else selection.size))
            }
        }
    }
    AlertDialog(visible = pending != null || deletion.running,
        onDismissRequest = { if (!deletion.running) pending = null },
        title = { val count = pending?.size ?: deletion.ids.size
            Text(pluralStringResource(R.plurals.delete_photos_title, count, count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.delete_photos_explanation))
                if (deletion.running) Text(stringResource(R.string.deleting_progress, deletion.completed, deletion.ids.size),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("deleting-photos"))
            }
        }, confirmButton = {
            if (!deletion.running) AlertDialogDefaults.ConfirmButton(
                modifier = Modifier.testTag("confirm-delete-selected"),
                onClick = { if (!deletion.running) pending?.let { onDelete(it.toSet()) } })
        }, dismissButton = {
            if (!deletion.running) AlertDialogDefaults.DismissButton(
                modifier = Modifier.testTag("cancel-delete-selected"), onClick = { if (!deletion.running) pending = null })
        })
}
