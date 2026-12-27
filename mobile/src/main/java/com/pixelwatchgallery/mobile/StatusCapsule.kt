package com.pixelwatchgallery.mobile

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val CAPSULE_EXPAND_MILLIS = 450

/** What the ring at the start of a capsule shows. */
internal sealed interface CapsuleProgress {
    data class Known(val fraction: Float) : CapsuleProgress
    data object Unknown : CapsuleProgress
    data class Done(@param:DrawableRes val icon: Int) : CapsuleProgress
}

/**
 * Status that lives in the header, after Google Photos' backup pill. The row is the anchor and never
 * moves; details unfold below it, and the gallery gives way at the same pace.
 */
@Composable
internal fun StatusCapsule(title: String, accent: Color, progress: CapsuleProgress, expanded: Boolean, onToggle: () -> Unit,
    toggleLabel: String, modifier: Modifier = Modifier, supporting: @Composable (() -> Unit)? = null,
    action: @Composable (() -> Unit)? = null, details: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(24.dp))
                .clickable(onClickLabel = toggleLabel, role = Role.Button, onClick = onToggle)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    when (progress) {
                        is CapsuleProgress.Known -> CircularProgressIndicator(progress = { progress.fraction }, color = accent,
                            strokeWidth = 3.dp, modifier = Modifier.fillMaxSize())
                        CapsuleProgress.Unknown -> CircularProgressIndicator(color = accent, strokeWidth = 3.dp,
                            modifier = Modifier.fillMaxSize().testTag("transfer-indeterminate"))
                        is CapsuleProgress.Done -> Icon(painterResource(progress.icon), null, Modifier.size(24.dp), accent)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = accent, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    supporting?.invoke()
                }
                action?.invoke()
                val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(CAPSULE_EXPAND_MILLIS, easing = LinearOutSlowInEasing), label = "chevron")
                Icon(painterResource(R.drawable.ic_expand), toggleLabel, Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
                    MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
            }
            // Space opens first, text follows. Both snap when animations are removed.
            AnimatedVisibility(expanded,
                enter = expandVertically(tween(CAPSULE_EXPAND_MILLIS, easing = LinearOutSlowInEasing), expandFrom = Alignment.Top) +
                    fadeIn(tween(CAPSULE_EXPAND_MILLIS - 150, delayMillis = 150)),
                exit = shrinkVertically(tween(300, easing = LinearOutSlowInEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(120))) {
                Column(Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = details)
            }
        }
    }
}
