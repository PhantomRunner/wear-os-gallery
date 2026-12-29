package com.pixelwatchgallery.mobile

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelwatchgallery.shared.update.UpdateRepository
import com.pixelwatchgallery.shared.update.advance

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val repository = TransferRepository.get(applicationContext)
        val updates = UpdateRepository.get(applicationContext)
        updates.isBusy = { repository.busy.value }
        setContent { GalleryTheme { GalleryRoute(repository, updates) } }
    }

    override fun onStart() {
        super.onStart()
        UpdateRepository.get(applicationContext).apply { visible = true; appOpened() }
    }

    override fun onStop() {
        UpdateRepository.get(applicationContext).visible = false
        super.onStop()
    }
}

@Composable
private fun GalleryRoute(repository: TransferRepository, updates: UpdateRepository) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("gallery_view", Context.MODE_PRIVATE) }
    val update by updates.state.collectAsStateWithLifecycle()
    val photos by repository.photos.collectAsStateWithLifecycle()
    val batch by repository.batch.collectAsStateWithLifecycle()
    val busy by repository.busy.collectAsStateWithLifecycle()
    val notice by repository.notice.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { repository.select(it) }
    // The header keeps a finished transfer until it is dismissed, including across restarts.
    var dismissed by remember { mutableStateOf(preferences.getString("dismissed_transfer", null)) }
    val state = remember(photos, batch, busy, notice, dismissed) {
        val progress = batch?.progress?.takeUnless { it.phase == BatchPhase.COMPLETED && batch?.id == dismissed }
        PhoneGalleryState(photos, progress, busy, notice, batch?.id)
    }
    GalleryScreen(state,
        onAdd = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onSend = repository::sendPending, onRetry = repository::retry, onRemove = repository::remove,
        onNoticeDismiss = repository::dismissNotice, onClearHistory = repository::clearHistory,
        onRetryMany = repository::retry, onRemoveMany = repository::remove,
        initialDensity = remember { preferences.getInt("density", 0) },
        onDensity = { preferences.edit { putInt("density", it) } },
        update = update, onUpdate = { updates.advance(context) },
        version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() },
        onCheckUpdate = updates::download,
        onTransferDismiss = {
            dismissed = batch?.id
            preferences.edit { putString("dismissed_transfer", batch?.id) }
        })
}
