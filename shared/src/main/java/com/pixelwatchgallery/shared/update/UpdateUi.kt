package com.pixelwatchgallery.shared.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pixelwatchgallery.shared.R

/** One label and one next step per phase, shared by the phone capsule and the watch button. */
@Composable
fun updateActionLabel(state: UpdateState): String = when (state.phase) {
    UpdatePhase.DOWNLOADING -> stringResource(R.string.update_downloading, ((state.progress ?: 0f) * 100).toInt())
    UpdatePhase.READY -> stringResource(R.string.update_ready, state.version.orEmpty())
    UpdatePhase.INSTALLING -> stringResource(R.string.update_installing)
    UpdatePhase.FAILED -> stringResource(R.string.update_retry)
    else -> stringResource(R.string.update_available, state.version.orEmpty())
}

@StringRes
fun updateErrorText(error: UpdateError): Int = when (error) {
    UpdateError.NETWORK -> R.string.update_error_network
    UpdateError.INVALID -> R.string.update_error_invalid
    UpdateError.INSTALL -> R.string.update_error_install
}

val UpdateState.actionable get() = phase in setOf(UpdatePhase.AVAILABLE, UpdatePhase.READY, UpdatePhase.FAILED)

fun UpdateRepository.advance(context: Context) {
    val current = state.value
    // Retrying checks the file again, and fetches it again only if it is missing or damaged.
    if (current.phase != UpdatePhase.READY) { if (current.actionable) download(); return }
    // Android asks once per app. If this device has no such screen, let the installer explain.
    val asked = !canRequestInstalls() && runCatching {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
    }.isSuccess
    if (!asked) install()
}
