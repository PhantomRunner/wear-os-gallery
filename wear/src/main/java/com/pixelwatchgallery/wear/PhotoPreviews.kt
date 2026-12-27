package com.pixelwatchgallery.wear

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.Log
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath

/**
 * One screen-sized copy per photo, so the grid and the viewer never decode a multi-megapixel
 * original. Copies live in the cache: Android may clear them, and they are rebuilt on demand.
 */
internal class PhotoPreviews(private val directory: File) {
    private val decoding = Semaphore(2)

    /** The preview, or the original when it is already small or cannot be converted. */
    suspend fun get(original: File): File = withContext(Dispatchers.IO) {
        val preview = file(original.nameWithoutExtension)
        if (preview.isFile) return@withContext preview
        decoding.withPermit {
            if (preview.isFile) return@withPermit preview
            try { if (create(original, preview)) preview else original }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("PhotoPreviews", "Using the original for ${original.name}", e)
                original
            }
        }
    }

    fun delete(id: String) { file(id).delete() }

    fun retain(ids: Set<String>) {
        directory.listFiles()?.forEach { if (it.nameWithoutExtension !in ids) it.delete() }
    }

    private fun file(id: String) = File(directory, "$id.webp")

    private fun create(original: File, preview: File): Boolean {
        var alreadySmall = false
        // ImageDecoder also applies the camera's EXIF rotation.
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(original)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest <= PREVIEW_PIXELS) alreadySmall = true
            else {
                val ratio = PREVIEW_PIXELS.toFloat() / longest
                decoder.setTargetSize((info.size.width * ratio).roundToInt().coerceAtLeast(1),
                    (info.size.height * ratio).roundToInt().coerceAtLeast(1))
            }
        }
        try {
            if (alreadySmall) return false
            directory.mkdirs()
            val temporary = File.createTempFile("preview", ".part", directory)
            try {
                temporary.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it)) }
                check(temporary.renameTo(preview))
            } finally { temporary.delete() }
            return true
        } finally { bitmap.recycle() }
    }

    private companion object { const val PREVIEW_PIXELS = 480 }
}

/** Coil model for everything except the zoomed-in detail, which still reads the original. */
internal data class PhotoPreview(val original: File)

internal class PhotoPreviewFetcher(private val original: File, private val previews: PhotoPreviews) : Fetcher {
    override suspend fun fetch(): FetchResult =
        SourceResult(ImageSource(previews.get(original).toOkioPath()), mimeType = null, dataSource = DataSource.DISK)

    class Factory(private val previews: PhotoPreviews) : Fetcher.Factory<PhotoPreview> {
        override fun create(data: PhotoPreview, options: Options, imageLoader: ImageLoader): Fetcher =
            PhotoPreviewFetcher(data.original, previews)
    }
}
