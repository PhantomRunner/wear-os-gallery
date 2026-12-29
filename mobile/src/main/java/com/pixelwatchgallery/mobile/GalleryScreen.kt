package com.pixelwatchgallery.mobile

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.pixelwatchgallery.shared.GridDensityState
import com.pixelwatchgallery.shared.R as SharedR
import com.pixelwatchgallery.shared.densityScale
import com.pixelwatchgallery.shared.pinchDensity
import com.pixelwatchgallery.shared.rememberAnimationsRemoved
import com.pixelwatchgallery.shared.update.UpdatePhase
import com.pixelwatchgallery.shared.update.UpdateState
import com.pixelwatchgallery.shared.update.actionable
import com.pixelwatchgallery.shared.update.updateActionLabel
import com.pixelwatchgallery.shared.update.updateErrorText
import kotlinx.coroutines.launch

/** Narrowest photo at each density; the column count follows from the window width. */
private val PHOTO_WIDTHS = listOf(148.dp, 104.dp, 76.dp)

internal fun photoColumns(window: Dp, level: Int, largeText: Boolean): Int {
    val narrowest = if (level == 0 && largeText) 180.dp else PHOTO_WIDTHS[level]
    val spacing = if (level == 0) 12.dp else 6.dp
    return ((window - 32.dp + spacing) / (narrowest + spacing)).toInt().coerceAtLeast(1)
}

@Composable
internal fun GalleryScreen(
    state: PhoneGalleryState,
    onAdd: () -> Unit,
    onSend: () -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
    onNoticeDismiss: () -> Unit = {},
    onClearHistory: suspend (Set<String>) -> Boolean = { false },
    onRetryMany: (Set<String>) -> Unit = {},
    onRemoveMany: (Set<String>) -> Unit = {},
    initialDensity: Int = 0,
    onDensity: (Int) -> Unit = {},
    update: UpdateState = UpdateState(),
    onUpdate: () -> Unit = {},
    version: String = "",
    onCheckUpdate: () -> Unit = {},
    onTransferDismiss: () -> Unit = {}
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var historyIds by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var clearFailed by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    // Empty means the gallery is browsing; ids that leave the visible tab drop out on their own.
    var picked by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        state.notice?.let { snackbar.showSnackbar(it); onNoticeDismiss() }
    }
    val selectedGrid = rememberLazyGridState()
    val sentGrid = rememberLazyGridState()
    val grid = if (selectedTab == 0) selectedGrid else sentGrid
    val visible = if (selectedTab == 0) state.selected else state.sent
    val selection = remember(picked, visible) { visible.filter { it.id in picked } }
    val selecting = selection.isNotEmpty()
    BackHandler(selecting) { picked = emptyList() }
    val selectTab: (Int) -> Unit = { selectedTab = it; picked = emptyList() }
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberAnimationsRemoved()
    val density = remember { GridDensityState(initialDensity, PHOTO_WIDTHS.size, scope) }
    val densityChanged = {
        onDensity(density.level)
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
    val largeText = LocalDensity.current.fontScale > 1.3f
    val gridWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val columns = remember(gridWidth, largeText) { { level: Int -> photoColumns(gridWidth, level, largeText) } }
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val compactHeight = windowHeight < 480.dp
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                val selectionBar = @Composable { SelectionBar(compactHeight, selection.size,
                    retryable = selection.count(state::canRetry), removable = selection.count(state::canRemove),
                    onClose = { picked = emptyList() },
                    onRetry = { onRetryMany(selection.filter(state::canRetry).map { it.id }.toSet()); picked = emptyList() },
                    onRemove = { onRemoveMany(selection.filter(state::canRemove).map { it.id }.toSet()); picked = emptyList() }) }
                // Only the title row changes, so the tabs and the photo being held stay put.
                if (compactHeight) {
                    if (selecting) selectionBar() else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        GalleryTabs(state, selectedTab, selectTab, Modifier.weight(1.5f))
                        DensityButton { if (density.cycle(grid, columns, reducedMotion)) densityChanged() }
                        FilledTonalIconButton(onClick = onAdd, enabled = !state.busy, modifier = Modifier.size(48.dp).testTag("add-photos")) {
                            GalleryIcon(R.drawable.ic_add, stringResource(R.string.add_photos))
                        }
                        SettingsButton { settings = true }
                    }
                } else {
                    if (selecting) selectionBar() else Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        // Small enough to stay on one line beside three buttons on a narrow phone with bold text.
                        Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        DensityButton { if (density.cycle(grid, columns, reducedMotion)) densityChanged() }
                        FilledTonalIconButton(onClick = onAdd, enabled = !state.busy, modifier = Modifier.size(48.dp).testTag("add-photos")) {
                            GalleryIcon(R.drawable.ic_add, stringResource(R.string.add_photos))
                        }
                        SettingsButton { settings = true }
                    }
                    GalleryTabs(state, selectedTab, selectTab)
                }
                state.progress?.takeIf { it.count > 0 }?.let { TransferSummary(it, state.transferId, compactHeight, onTransferDismiss) }
                if (update.needsAttention && !state.busy) UpdateCapsule(update, onUpdate)
            }
        },
        bottomBar = {
            if (selectedTab == 0 && state.showSendBar && !selecting) SendBar(state, compactHeight, onSend)
        }
    ) { padding ->
        val dense = density.level > 0
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
            .pinchDensity(density, grid, reducedMotion, columns, densityChanged)) {
            LazyVerticalGrid(columns = GridCells.Fixed(columns(density.level)),
                state = grid,
                modifier = Modifier.fillMaxSize().densityScale(density).testTag("photo-grid"),
                contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 16.dp)) {
                if (selectedTab == 1 && state.sent.isNotEmpty()) {
                    item(key = "clear-history", span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(enabled = !state.busy && !clearing, onClick = {
                                historyIds = state.sent.map { it.id }; clearFailed = false
                            }, modifier = Modifier.heightIn(min = 48.dp).testTag("clear-history")) {
                                Text(stringResource(R.string.clear_history))
                            }
                        }
                    }
                }
                if (visible.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyGallery(firstLaunch = state.photos.isEmpty(), sentTab = selectedTab == 1,
                            enabled = !state.busy, onAdd = onAdd)
                    }
                } else {
                    item(key = "hint", span = { GridItemSpan(maxLineSpan) }) {
                        Text(stringResource(if (selectedTab == 0) R.string.selected_hint else R.string.sent_hint),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
                    }
                    items(visible, key = { it.id }, contentType = { GridDensityState.PHOTO_CONTENT }) { photo ->
                        PhotoCard(photo, dense, selected = if (selecting) photo.id in picked else null,
                            canRetry = state.canRetry(photo), onDetails = { detailId = photo.id }, onRetry = { onRetry(photo.id) },
                            onPick = { picked = if (photo.id in picked) picked - photo.id else picked + photo.id })
                    }
                }
            }
        }
    }
    // Resolve against live state so a late receipt updates an open sheet too.
    state.photos.firstOrNull { it.id == detailId }?.let { photo ->
        PhotoDetails(photo, state.canRetry(photo), state.canRemove(photo),
            onDismiss = { detailId = null }, onRetry = { onRetry(photo.id); detailId = null },
            onRemove = { onRemove(photo.id); detailId = null })
    }
    if (settings) SettingsSheet(version, update, state.busy, onCheckUpdate, onUpdate, onDismiss = { settings = false })
    historyIds?.let { ids ->
        AlertDialog(onDismissRequest = { if (!clearing) historyIds = null },
            title = { Text(pluralStringResource(R.plurals.clear_history_title, ids.size, ids.size)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.clear_history_explanation))
                if (clearFailed) Text(stringResource(R.string.clear_history_failed), color = MaterialTheme.colorScheme.error)
                if (clearing) CircularProgressIndicator(Modifier.size(24.dp).testTag("clearing-history"))
            } },
            confirmButton = {
                TextButton(enabled = !state.busy && !clearing, modifier = Modifier.heightIn(min = 48.dp).testTag("confirm-clear-history"),
                    onClick = {
                        clearing = true
                        scope.launch {
                            try {
                                if (onClearHistory(ids.toSet())) { historyIds = null; clearFailed = false }
                                else clearFailed = true
                            } finally { clearing = false }
                        }
                    }) { Text(stringResource(if (clearFailed) R.string.retry else R.string.clear_history)) }
            }, dismissButton = {
                TextButton(enabled = !clearing, onClick = { historyIds = null },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("cancel-clear-history")) { Text(stringResource(R.string.cancel)) }
            })
    }
}

@Composable
private fun GalleryTabs(state: PhoneGalleryState, selectedTab: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    TabRow(selectedTabIndex = selectedTab, modifier = modifier, containerColor = MaterialTheme.colorScheme.background,
        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)) }) {
        Tab(selected = selectedTab == 0, onClick = { onSelect(0) }, modifier = Modifier.testTag("tab-selected"),
            text = { Text(stringResource(R.string.tab_selected, state.selected.size)) })
        Tab(selected = selectedTab == 1, onClick = { onSelect(1) }, modifier = Modifier.testTag("tab-sent"),
            text = { Text(stringResource(R.string.tab_sent, state.sent.size)) })
    }
}

@Composable
private fun SendBar(state: PhoneGalleryState, compact: Boolean, onSend: () -> Unit) {
    val insets = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 20.dp, vertical = 12.dp)
    val caption = stringResource(if (state.busy || (state.awaitingReceipt && state.readyCount == 0)) R.string.receipt_hint
        else R.string.original_quality)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        if (compact) {
            Row(insets, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(caption, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SendButton(state, onSend, Modifier.weight(1f))
            }
        } else {
            Column(insets, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SendButton(state, onSend, Modifier.fillMaxWidth())
                Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun SendButton(state: PhoneGalleryState, onSend: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onSend, enabled = !state.busy && state.readyCount > 0,
        modifier = modifier.heightIn(min = 56.dp).testTag("send-button")) {
        if (!state.busy && state.readyCount > 0) {
            GalleryIcon(R.drawable.ic_upload, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.send_count, state.readyCount), textAlign = TextAlign.Center)
        } else Text(stringResource(if (state.busy) phaseLabel(state.progress?.phase ?: BatchPhase.PREPARING)
            else R.string.status_queued), textAlign = TextAlign.Center)
    }
}

@Composable
private fun TransferSummary(progress: TransferProgress, transferId: String?, compactHeight: Boolean, onDismiss: () -> Unit) {
    val failed = progress.failed > 0
    // A failure opens the details by itself, once; short windows keep the room for photos.
    var expanded by rememberSaveable(transferId, failed) { mutableStateOf(failed && !compactHeight) }
    val complete = progress.phase == BatchPhase.COMPLETED
    val accent = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val percent = progress.percent
    StatusCapsule(title = stringResource(phaseLabel(progress.phase)), accent = accent,
        progress = when {
            complete -> CapsuleProgress.Done(R.drawable.ic_check)
            failed -> CapsuleProgress.Done(R.drawable.ic_error)
            percent == null -> CapsuleProgress.Unknown
            else -> CapsuleProgress.Known(percent / 100f)
        },
        expanded = expanded, onToggle = { expanded = !expanded },
        toggleLabel = stringResource(if (expanded) R.string.hide_transfer_details else R.string.show_transfer_details),
        modifier = Modifier.testTag("transfer-summary"),
        supporting = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pluralStringResource(R.plurals.received_count, progress.count, progress.received, progress.count),
                    style = MaterialTheme.typography.bodySmall)
                percent?.let { Text(stringResource(R.string.received_percent, it),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        action = if (complete) { {
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).testTag("dismiss-transfer")) {
                GalleryIcon(R.drawable.ic_close, stringResource(R.string.dismiss_transfer), Modifier.size(20.dp))
            }
        } } else null) {
        if (failed) Text(pluralStringResource(R.plurals.failed_count, progress.failed, progress.failed),
            style = MaterialTheme.typography.bodySmall, color = accent)
        val context = LocalContext.current
        Text(progress.totalBytes?.let { stringResource(R.string.received_bytes,
            Formatter.formatShortFileSize(context, progress.confirmedBytes), Formatter.formatShortFileSize(context, it)) }
            ?: stringResource(R.string.unknown_total), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.receipt_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UpdateCapsule(update: UpdateState, onUpdate: () -> Unit) {
    var expanded by rememberSaveable(update.error) { mutableStateOf(update.error != null) }
    val accent = if (update.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val running = update.phase == UpdatePhase.DOWNLOADING || update.phase == UpdatePhase.INSTALLING
    StatusCapsule(title = stringResource(R.string.update_title, update.version.orEmpty()), accent = accent,
        progress = update.progress?.let { CapsuleProgress.Known(it) } ?: if (running) CapsuleProgress.Unknown
            else CapsuleProgress.Done(if (update.error != null) R.drawable.ic_error else R.drawable.ic_refresh),
        expanded = expanded, onToggle = { expanded = !expanded },
        toggleLabel = stringResource(if (expanded) R.string.hide_update_details else R.string.show_update_details),
        modifier = Modifier.testTag("update-capsule"),
        supporting = if (running) { { Text(updateActionLabel(update), style = MaterialTheme.typography.bodySmall) } } else null,
        action = if (update.actionable) { {
            TextButton(onClick = onUpdate, modifier = Modifier.heightIn(min = 48.dp).testTag("update-action")) {
                Text(stringResource(when {
                    update.phase == UpdatePhase.READY -> R.string.update_install
                    update.phase == UpdatePhase.FAILED -> R.string.retry
                    else -> R.string.update_download
                }))
            }
        } } else null) {
        update.error?.let { Text(stringResource(updateErrorText(it)), style = MaterialTheme.typography.bodySmall, color = accent) }
        Text(stringResource(R.string.update_details, Formatter.formatShortFileSize(context, update.sizeBytes)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DensityButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).testTag("grid-density")) {
        GalleryIcon(SharedR.drawable.ic_grid, stringResource(SharedR.string.change_grid_size), Modifier.size(22.dp),
            MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SelectionBar(compact: Boolean, count: Int, retryable: Int, removable: Int, onClose: () -> Unit, onRetry: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 56.dp else 68.dp).padding(horizontal = 8.dp).testTag("selection-bar"),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            GalleryIcon(R.drawable.ic_close, stringResource(R.string.stop_selecting))
        }
        Text(pluralStringResource(R.plurals.photos_selected, count, count), Modifier.weight(1f).padding(start = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
        if (retryable > 0) TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp).testTag("retry-picked")) {
            Text(stringResource(R.string.retry))
        }
        TextButton(onClick = onRemove, enabled = removable > 0, modifier = Modifier.heightIn(min = 48.dp).testTag("remove-picked")) {
            Text(stringResource(R.string.remove_count, removable))
        }
    }
}

@Composable
private fun EmptyGallery(firstLaunch: Boolean, sentTab: Boolean, enabled: Boolean, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center) {
            GalleryIcon(if (sentTab) R.drawable.ic_check else R.drawable.ic_watch, null,
                Modifier.size(42.dp), MaterialTheme.colorScheme.primary)
        }
        val title = if (sentTab) R.string.empty_sent_title else if (firstLaunch) R.string.empty_first_title else R.string.empty_selected_title
        val body = if (sentTab) R.string.empty_sent_body else if (firstLaunch) R.string.empty_first_body else R.string.empty_selected_body
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!sentTab) {
            Button(onClick = onAdd, enabled = enabled, modifier = Modifier.heightIn(min = 52.dp).testTag("empty-add")) {
                GalleryIcon(R.drawable.ic_add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_photos))
            }
            Text(stringResource(R.string.supported_formats), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (firstLaunch) Text(stringResource(R.string.setup_hint), Modifier.padding(top = 18.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center)
        }
    }
}

/** [selected] is null while browsing. Tap opens or toggles; holding starts a selection. */
@Composable
private fun PhotoCard(photo: TransferPhoto, dense: Boolean, selected: Boolean?, canRetry: Boolean,
    onDetails: () -> Unit, onRetry: () -> Unit, onPick: () -> Unit) {
    val shape = RoundedCornerShape(if (dense) 12.dp else 20.dp)
    val selecting = selected != null
    val status = stringResource(statusLabel(photo.state))
    Card(shape = shape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.testTag("photo-${photo.id}")
            .then(if (selected == true) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .semantics {
                if (selected != null) this.selected = selected
                // A dense tile shows only the picture, so speak what the large card spells out.
                if (dense) { contentDescription = photo.name; stateDescription = status }
            }
            .clip(shape).combinedClickable(onClickLabel = stringResource(if (selecting) R.string.toggle_selection else R.string.photo_details),
                onLongClickLabel = stringResource(R.string.toggle_selection), onLongClick = onPick,
                onClick = if (selecting) onPick else onDetails)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            PhotoPreview(photo)
            if (selected == true) Box(Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                GalleryIcon(R.drawable.ic_check, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onPrimary)
            }
            if (dense) StatusBadge(photo.state, Modifier.align(Alignment.BottomEnd).padding(6.dp))
            else if (!selecting) FilledIconButton(onClick = onDetails, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xE619211C), contentColor = Color.White)) {
                GalleryIcon(R.drawable.ic_more, stringResource(R.string.photo_options, photo.name))
            }
        }
        if (!dense) Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(photo.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(formatSize(photo.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PhotoStatus(photo.state)
            if (photo.state == TransferState.FAILED && !selecting) {
                val retryDescription = stringResource(R.string.retry_photo, photo.name)
                TextButton(onClick = onRetry, enabled = canRetry, modifier = Modifier.heightIn(min = 48.dp)
                    .testTag("retry-${photo.id}").semantics { contentDescription = retryDescription }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    GalleryIcon(R.drawable.ic_refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.retry))
                }
            }
        }
    }
}

/** Ready and received photos need no badge: their tab already says so. */
@Composable
private fun StatusBadge(state: TransferState, modifier: Modifier) {
    if (state == TransferState.IDLE || state == TransferState.CONFIRMED) return
    val failed = state == TransferState.FAILED
    Box(modifier.size(24.dp).background(if (failed) MaterialTheme.colorScheme.errorContainer else Color(0xE619211C), CircleShape),
        contentAlignment = Alignment.Center) {
        GalleryIcon(if (failed) R.drawable.ic_error else R.drawable.ic_watch, null, Modifier.size(16.dp),
            if (failed) MaterialTheme.colorScheme.onErrorContainer else Color.White)
    }
}

@Composable
private fun PhotoPreview(photo: TransferPhoto) {
    val context = LocalContext.current
    var failed by remember(photo.uri) { mutableStateOf(false) }
    val request = remember(context, photo.uri) {
        ImageRequest.Builder(context).data(photo.uri).precision(Precision.INEXACT).scale(Scale.FIT).crossfade(false).build()
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(), onError = { failed = true }, onSuccess = { failed = false })
        if (failed) Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryIcon(R.drawable.ic_photo, null, Modifier.size(32.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.preview_unavailable), style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PhotoStatus(state: TransferState) {
    val color = when (state) {
        TransferState.FAILED -> MaterialTheme.colorScheme.error
        TransferState.CONFIRMED -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        GalleryIcon(when (state) {
            TransferState.FAILED -> R.drawable.ic_error
            TransferState.CONFIRMED -> R.drawable.ic_check
            TransferState.IDLE -> R.drawable.ic_upload
            else -> R.drawable.ic_watch
        }, null, Modifier.size(16.dp), color)
        Text(stringResource(statusLabel(state)), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoDetails(photo: TransferPhoto, canRetry: Boolean, canRemove: Boolean,
    onDismiss: () -> Unit, onRetry: () -> Unit, onRemove: () -> Unit) {
    var technical by rememberSaveable(photo.id) { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        // This Material version chooses dialog system bars from the device theme.
        // Keep them legible when the device uses light mode and our app stays dark.
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().testTag("photo-details"),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.photo_details), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        GalleryIcon(R.drawable.ic_close, stringResource(R.string.close_details))
                    }
                }
            }
            item { Text(photo.name, style = MaterialTheme.typography.titleMedium) }
            item { PhotoStatus(photo.state) }
            item { Text(formatSize(photo.sizeBytes), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (photo.state == TransferState.FAILED) item { Text(photo.detail, color = MaterialTheme.colorScheme.error) }
            if (photo.state == TransferState.QUEUED) item { Text(stringResource(R.string.receipt_hint), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if ((photo.sizeBytes ?: 0) > LARGE_PHOTO_BYTES) item {
                Text(stringResource(R.string.large_original), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
            }
            if (photo.state != TransferState.FAILED) item {
                TextButton(onClick = { technical = !technical }) { Text(stringResource(R.string.technical_details)) }
                if (technical) Text(photo.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (photo.state == TransferState.FAILED || photo.state == TransferState.QUEUED) item {
                Button(onClick = onRetry, enabled = canRetry, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("detail-retry")) {
                    Text(stringResource(if (photo.state == TransferState.QUEUED) R.string.retry_confirmation else R.string.retry))
                }
            }
            item {
                OutlinedButton(onClick = onRemove, enabled = canRemove, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("detail-remove")) {
                    Text(stringResource(if (photo.state == TransferState.CONFIRMED) R.string.remove_history else R.string.remove_selection))
                }
            }
            item { Text(stringResource(R.string.remove_explanation), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun formatSize(bytes: Long?): String = bytes?.let { Formatter.formatShortFileSize(LocalContext.current, it) }
    ?: stringResource(R.string.size_unknown)

@Composable
private fun GalleryIcon(@DrawableRes icon: Int, description: String?, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current) = Icon(painterResource(icon), description, modifier, tint)

@StringRes internal fun statusLabel(state: TransferState): Int = when (state) {
    TransferState.IDLE -> R.string.status_ready
    TransferState.PREPARING -> R.string.status_preparing
    TransferState.WAITING_FOR_WATCH -> R.string.status_finding_watch
    TransferState.SENDING -> R.string.status_sending
    TransferState.QUEUED -> R.string.status_queued
    TransferState.CONFIRMED -> R.string.status_confirmed
    TransferState.FAILED -> R.string.status_failed
}

@StringRes internal fun phaseLabel(phase: BatchPhase): Int = when (phase) {
    BatchPhase.IDLE -> R.string.phase_idle
    BatchPhase.PREPARING -> R.string.status_preparing
    BatchPhase.WAITING_FOR_WATCH -> R.string.status_finding_watch
    BatchPhase.SENDING -> R.string.status_sending
    BatchPhase.WAITING_FOR_CONFIRMATION -> R.string.status_queued
    BatchPhase.COMPLETED -> R.string.phase_complete
    BatchPhase.FAILED -> R.string.phase_failed
}
