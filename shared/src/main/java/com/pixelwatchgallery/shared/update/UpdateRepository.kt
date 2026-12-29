package com.pixelwatchgallery.shared.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.pixelwatchgallery.shared.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

enum class UpdatePhase { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, READY, INSTALLING, FAILED }
enum class UpdateError { NETWORK, INVALID, INSTALL }

data class UpdateState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val version: String? = null,
    val sizeBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val error: UpdateError? = null
) {
    val progress: Float? get() = if (phase == UpdatePhase.DOWNLOADING && sizeBytes > 0)
        (downloadedBytes.toFloat() / sizeBytes).coerceIn(0f, 1f) else null
    /** Routine checks stay quiet; the interface speaks up only when there is something to do. */
    val needsAttention get() = version != null && phase !in setOf(UpdatePhase.IDLE, UpdatePhase.CHECKING, UpdatePhase.CURRENT)
}

/**
 * Updates this app from the project's GitHub releases. The phone and the watch each fetch their own
 * APK. A file is offered for installation only if its digest, package, version and signer all match;
 * Android checks the signer again when it installs.
 */
class UpdateRepository private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val work = Mutex()
    private val preferences by lazy { context.getSharedPreferences("app_update", Context.MODE_PRIVATE) }
    private val directory by lazy { File(context.cacheDir, "updates") }
    private val installed by lazy { context.packageManager.getPackageInfo(context.packageName, signerFlags) }
    private val installedVersion by lazy { AppVersion.find("v" + installed.versionName.orEmpty()) }
    private val asset by lazy {
        context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            .metaData?.getString("com.pixelwatchgallery.update.asset") ?: error("Missing update asset name.")
    }
    private val mutableState = MutableStateFlow(UpdateState())
    val state = mutableState.asStateFlow()

    /** Replacing the package kills the process, so nothing is installed behind the user's back while these hold. */
    @Volatile var visible = false
    @Volatile var isBusy: () -> Boolean = { false }

    /** Called whenever the app comes to the foreground. */
    fun appOpened() {
        scope.launch {
            UpdateJobService.schedule(context)
            val now = System.currentTimeMillis()
            val last = preferences.getLong("checked", 0)
            refresh(checkNetwork = now - last !in 0 until CHECK_INTERVAL, force = false)
        }
    }

    /** A manual check, a retry or a tap on "Download": metered data is the user's choice here. */
    fun download() { scope.launch { refresh(checkNetwork = true, force = true) } }

    fun install() { scope.launch { exclusive { installReady() } } }

    fun canRequestInstalls(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Background pass. Installs only if Android lets this app replace itself without a prompt. */
    internal suspend fun runInBackground() {
        refresh(checkNetwork = true, force = false)
        if (state.value.phase == UpdatePhase.READY && !visible && !isBusy() && canInstallSilently()) exclusive { installReady() }
    }

    private suspend fun exclusive(block: suspend () -> Unit) {
        if (!work.tryLock()) return
        try { block() } finally { work.unlock() }
    }

    private suspend fun refresh(checkNetwork: Boolean, force: Boolean) = exclusive {
        if (state.value.phase == UpdatePhase.INSTALLING) return@exclusive
        var release = AppRelease.decode(preferences.getString("release", null))?.takeIf(::isNewer)
        try {
            if (checkNetwork) {
                if (release == null) mutableState.value = UpdateState(UpdatePhase.CHECKING)
                release = ReleaseCatalog.newest(fetchReleases(), BuildConfig.UPDATE_REPOSITORY, asset)?.takeIf(::isNewer)
                preferences.edit().putLong("checked", System.currentTimeMillis()).putString("release", release?.encode()).apply()
            }
            val target = release
            if (target == null) {
                directory.deleteRecursively()
                mutableState.value = UpdateState(if (checkNetwork) UpdatePhase.CURRENT else UpdatePhase.IDLE)
                return@exclusive
            }
            val file = apk(target)
            when {
                file.length() == target.sizeBytes && mismatch(file, target) == null -> mutableState.value = target.state(UpdatePhase.READY)
                // A release that failed verification stays rejected until its file changes or the user retries.
                !force && preferences.getString("rejected", null) == target.encode() ->
                    mutableState.value = target.state(UpdatePhase.FAILED, UpdateError.INVALID)
                force || !isMetered() -> { fetch(target, file); mutableState.value = target.state(UpdatePhase.READY) }
                else -> mutableState.value = target.state(UpdatePhase.AVAILABLE)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Update check failed", e)
            val error = if (e is InvalidUpdate) UpdateError.INVALID else UpdateError.NETWORK
            if (e is InvalidUpdate) preferences.edit().putString("rejected", release?.encode()).apply()
            // Being offline is not news. Report it only after a tap, or once an update is known.
            mutableState.value = release?.state(UpdatePhase.FAILED, error)
                ?: UpdateState(if (force) UpdatePhase.FAILED else UpdatePhase.IDLE, error = error)
        }
    }

    private fun isNewer(release: AppRelease) = installedVersion?.let { release.version > it } == true
    private fun apk(release: AppRelease) = File(directory, "$asset-${release.version}.apk")
    private fun AppRelease.state(phase: UpdatePhase, error: UpdateError? = null) =
        UpdateState(phase, version.toString(), sizeBytes, error = error)

    private fun isMetered() = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    private fun open(url: String, accept: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("Accept", accept)
        setRequestProperty("User-Agent", "PixelWatchGallery-Updater")
        if (responseCode != HttpURLConnection.HTTP_OK) {
            val code = responseCode
            disconnect()
            throw IOException("HTTP $code")
        }
    }

    private fun fetchReleases(): String {
        val connection = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPOSITORY}/releases?per_page=10", "application/vnd.github+json")
        return try { connection.inputStream.bufferedReader().use { it.readText() } } finally { connection.disconnect() }
    }

    private suspend fun fetch(release: AppRelease, target: File) {
        directory.deleteRecursively()
        check(directory.mkdirs()) { "Cannot create update storage." }
        val temporary = File(directory, "download.part")
        mutableState.value = release.state(UpdatePhase.DOWNLOADING)
        val connection = open(release.url, "application/octet-stream")
        try {
            connection.inputStream.use { input -> temporary.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                var published = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > release.sizeBytes) throw InvalidUpdate("Larger than announced")
                    output.write(buffer, 0, count)
                    if (total - published >= release.sizeBytes / 50 || total == release.sizeBytes) {
                        published = total
                        mutableState.value = mutableState.value.copy(downloadedBytes = total)
                    }
                }
                if (total != release.sizeBytes) throw IOException("Download ended early")
            } }
            mismatch(temporary, release)?.let { throw InvalidUpdate(it) }
            check(temporary.renameTo(target)) { "Cannot store the update." }
        } finally {
            connection.disconnect()
            temporary.delete()
        }
    }

    /** Why this file must not be installed, or null if every check passes. */
    private fun mismatch(file: File, release: AppRelease): String? {
        if (!file.isFile) return "The downloaded file is missing"
        if (release.sha256 != null && sha256(file) != release.sha256) return "The digest differs from the release"
        val archive = context.packageManager.getPackageArchiveInfo(file.path, signerFlags) ?: return "Not a readable APK"
        if (archive.packageName != context.packageName) return "Built for another package: ${archive.packageName}"
        val offered = PackageInfoCompat.getLongVersionCode(archive)
        val current = PackageInfoCompat.getLongVersionCode(installed)
        if (offered <= current) return "versionCode $offered is not above the installed $current"
        // Some releases of Android do not report signers for a file. The installer still enforces them.
        val signers = signers(archive)
        return if (signers.isEmpty() || signers == signers(installed)) null else "Signed with a different key"
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun canInstallSilently(): Boolean = Build.VERSION.SDK_INT >= 31 && canRequestInstalls() &&
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName == context.packageName

    private fun installReady() {
        val release = AppRelease.decode(preferences.getString("release", null))?.takeIf(::isNewer) ?: return
        val file = apk(release)
        mutableState.value = release.state(UpdatePhase.INSTALLING)
        try {
            mismatch(file, release)?.let { throw IOException(it) }
            val installer = context.packageManager.packageInstaller
            installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
            val parameters = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(parameters)
            installer.openSession(id).use { session ->
                session.openWrite("update.apk", 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val intent = Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName)
                // The installer adds its status and confirmation screen, so this must stay mutable.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not start the installation", e)
            mutableState.value = release.state(UpdatePhase.FAILED, UpdateError.INSTALL)
        }
    }

    internal fun installFinished(status: Int, message: String?) {
        val current = state.value
        mutableState.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState(UpdatePhase.CURRENT)
            // Declining is a choice, not a failure: keep the downloaded update on offer.
            PackageInstaller.STATUS_FAILURE_ABORTED -> current.copy(phase = UpdatePhase.READY, error = null)
            else -> {
                Log.w(TAG, "Installation failed: $status $message")
                current.copy(phase = UpdatePhase.FAILED, error = UpdateError.INSTALL)
            }
        }
    }

    private class InvalidUpdate(message: String) : IOException(message)

    companion object {
        private const val TAG = "GalleryUpdate"
        private const val CHECK_INTERVAL = 6 * 60 * 60 * 1000L

        @Suppress("DEPRECATION")
        private val signerFlags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

        @Suppress("DEPRECATION")
        private fun signers(info: PackageInfo): Set<String> {
            val certificates = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
            return certificates.orEmpty().map { it.toCharsString() }.toSet()
        }

        @Volatile private var instance: UpdateRepository? = null
        fun get(context: Context): UpdateRepository = instance ?: synchronized(this) {
            instance ?: UpdateRepository(context.applicationContext).also { instance = it }
        }
    }
}
