package com.pixelwatchgallery.shared

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Fingers must spread or close by this much to move one density level. */
const val PINCH_STEP = 1.3f

/** +1 shows more, smaller photos; -1 shows fewer, larger ones; 0 keeps the current level. */
fun densityStep(zoom: Float): Int = when {
    !zoom.isFinite() || zoom <= 0f -> 0
    zoom >= PINCH_STEP -> -1
    zoom <= 1f / PINCH_STEP -> 1
    else -> 0
}

/** Next level in this direction whose column count differs, or null at either end. */
fun nextDensity(level: Int, direction: Int, levels: Int, columns: (Int) -> Int): Int? {
    if (direction == 0) return null
    var next = level + direction
    while (next in 0 until levels) {
        if (columns(next) != columns(level)) return next
        next += direction
    }
    return null
}

/**
 * Grid density that follows a pinch, after Apple Photos: the photo under the fingers is the anchor,
 * everything around the grid stays still, and the grid always rests on whole columns.
 */
@Stable
class GridDensityState(initialLevel: Int, private val levels: Int, private val scope: CoroutineScope) {
    var level by mutableIntStateOf(initialLevel.coerceIn(0, levels - 1))
        private set
    internal var scale by mutableFloatStateOf(1f)
        private set
    internal var origin by mutableStateOf(TransformOrigin.Center)
        private set
    private var settling: Job? = null

    fun canStep(direction: Int, columns: (Int) -> Int) = nextDensity(level, direction, levels, columns) != null

    /** Buttons and keys use the middle of the screen as the anchor, unless the grid is at its top. */
    fun step(direction: Int, grid: LazyGridState, columns: (Int) -> Int, reducedMotion: Boolean): Boolean {
        origin = TransformOrigin.Center
        return commit(direction, grid, columns, null, 1f, reducedMotion)
    }

    /** The one-tap alternative to pinching: denser, then back to the largest photos. */
    fun cycle(grid: LazyGridState, columns: (Int) -> Int, reducedMotion: Boolean): Boolean =
        step(1, grid, columns, reducedMotion) || step(-level, grid, columns, reducedMotion)

    internal fun track(zoom: Float, focus: Offset, width: Int, height: Int, grid: LazyGridState,
        columns: (Int) -> Int, reducedMotion: Boolean): Boolean {
        val direction = densityStep(zoom)
        // While the previous step is still settling, keep its anchor and only count finger travel.
        val settlingNow = settling?.isActive == true
        if (!settlingNow && focus.isSpecified && width > 0 && height > 0) {
            origin = TransformOrigin(focus.x / width, focus.y / height)
        }
        if (direction != 0 && commit(direction, grid, columns, focus, if (settlingNow) scale else zoom, reducedMotion)) return true
        if (!settlingNow && !reducedMotion) {
            // Resist past the last level so the limit can be felt without leaving the grid.
            val wanted = if (zoom > 1f) -1 else 1
            scale = if (canStep(wanted, columns)) zoom.coerceIn(1f / PINCH_STEP, PINCH_STEP) else (1f + (zoom - 1f) * 0.15f).coerceIn(0.92f, 1.08f)
        }
        return false
    }

    internal fun release() { if (settling?.isActive != true && scale != 1f) settle(scale) }

    private fun commit(direction: Int, grid: LazyGridState, columns: (Int) -> Int, focus: Offset?, from: Float,
        reducedMotion: Boolean): Boolean {
        val next = nextDensity(level, direction, levels, columns) ?: return false
        // New cell size divided by the old one.
        val ratio = columns(level).toFloat() / columns(next)
        anchor(grid, focus, ratio)
        level = next
        // Start from the size already on screen, so changing columns never looks like a jump.
        settle(if (reducedMotion) 1f else from / ratio)
        return true
    }

    private fun anchor(grid: LazyGridState, focus: Offset?, ratio: Float) {
        val info = grid.layoutInfo
        if (focus == null && grid.firstVisibleItemIndex == 0) return
        val y = info.viewportStartOffset + (focus?.y ?: ((info.viewportEndOffset - info.viewportStartOffset) / 2f))
        val item = info.visibleItemsInfo.filter { it.contentType == PHOTO_CONTENT }.minByOrNull { item ->
            val top = item.offset.y.toFloat()
            val left = item.offset.x.toFloat()
            abs(y - y.coerceIn(top, top + item.size.height)) +
                if (focus == null) 0f else abs(focus.x - focus.x.coerceIn(left, left + item.size.width))
        } ?: return
        val within = ((y - item.offset.y) / item.size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
        val top = y - within * item.size.height * ratio
        grid.requestScrollToItem(item.index, -top.toInt())
    }

    private fun settle(from: Float) {
        settling?.cancel()
        scale = from
        if (from == 1f) return
        settling = scope.launch {
            animate(from, 1f, animationSpec = tween(SETTLE_MILLIS, easing = FastOutSlowInEasing)) { value, _ -> scale = value }
        }
    }

    companion object {
        /** Lazy grid content type shared by both apps; headers never become the anchor. */
        const val PHOTO_CONTENT = "photo"
        const val SETTLE_MILLIS = 350
    }
}

/** Put this on a container around the grid, so the gesture is measured in still coordinates. */
fun Modifier.pinchDensity(state: GridDensityState, grid: LazyGridState, reducedMotion: Boolean,
    columns: (Int) -> Int, onStep: () -> Unit): Modifier = clipToBounds()
    .onKeyEvent { event ->
        val direction = when (event.key) {
            Key.Plus, Key.Equals, Key.NumPadAdd, Key.ZoomIn -> -1
            Key.Minus, Key.NumPadSubtract, Key.ZoomOut -> 1
            else -> return@onKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown && state.step(direction, grid, columns, reducedMotion)) onStep()
        true
    }
    .pointerInput(state, grid, reducedMotion, columns) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var zoom = 1f
            var pinching = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                    zoom *= event.calculateZoom()
                    if (abs(zoom - 1f) > 0.04f) pinching = true
                    if (pinching && state.track(zoom, event.calculateCentroid(), size.width, size.height, grid, columns, reducedMotion)) {
                        zoom = 1f
                        onStep()
                    }
                }
                // Once this is a pinch, the last lifted finger must not scroll or open a photo.
                if (pinching) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
            state.release()
        }
    }

/** Put this on the grid itself. */
fun Modifier.densityScale(state: GridDensityState): Modifier = graphicsLayer {
    scaleX = state.scale
    scaleY = state.scale
    transformOrigin = state.origin
}
