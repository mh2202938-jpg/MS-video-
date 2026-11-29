package com.example.ui.components

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.ImageReader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * High-performance, OOM-safe singleton video thumbnail loader engineered for 5,000+ videos,
 * INCLUDING 10-bit HEVC Main10 MKV / AV1 / VP9 / AVI files that Android's MediaCodec rejects!
 *
 * Loading pipeline:
 * 1. Bounded in-memory LruCache (capped at 24 MB) — instant (<1ms)
 * 2. Persistent JPEG disk cache (`cacheDir/ms_video_thumbs/`) — instant across app restarts
 * 3. Android ContentResolver.loadThumbnail (API 29+) / MediaStore.Video.Thumbnails (API 24-28)
 * 4. MediaMetadataRetriever scaled frame
 * 5. Native LibVLC / FFmpeg Software Thumbnail Extractor (offscreen ImageReader Surface) — decodes
 *    10-bit HEVC Main10 MKV (anime/4K) thumbnails cleanly on a serialized 1-thread worker!
 */
object VideoThumbnailCache {

    private const val TAG = "VideoThumbnailCache"
    private const val THUMB_WIDTH = 320
    private const val THUMB_HEIGHT = 180

    @OptIn(ExperimentalCoroutinesApi::class)
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(
        Runtime.getRuntime().availableProcessors().coerceIn(2, 3)
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val vlcThumbDispatcher = Dispatchers.IO.limitedParallelism(1)

    @Volatile
    private var sharedThumbLibVlc: LibVLC? = null

    private val imageReaderHandler: Handler by lazy {
        val thread = HandlerThread("ms-vlc-thumb-reader").apply { start() }
        Handler(thread.looper)
    }

    private val memoryCache: LruCache<String, Bitmap> = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheKb = (maxKb / 10).coerceIn(6 * 1024, 24 * 1024)
        object : LruCache<String, Bitmap>(cacheKb) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return (value.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    fun getCached(uriString: String): Bitmap? = memoryCache.get(uriString)

    suspend fun loadThumbnail(context: Context, uriString: String): Bitmap? {
        memoryCache.get(uriString)?.let { return it }

        val appCtx = context.applicationContext
        val fastLoaded = withContext(decodeDispatcher) {
            if (!isActive) return@withContext null
            memoryCache.get(uriString)?.let { return@withContext it }

            // 1. Disk cache check (instant RGB_565 decode for previously cached thumbnails!)
            loadFromDiskCache(appCtx, uriString)?.let { diskBmp ->
                memoryCache.put(uriString, diskBmp)
                return@withContext diskBmp
            }

            if (!isActive) return@withContext null
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null

            val rawBmp = loadViaMediaStoreOrContentResolver(appCtx, uri)
                ?: if (isActive) loadViaMetadataRetriever(appCtx, uri) else null

            val bmp = normalizeThumbnailBitmap(rawBmp)
            if (bmp != null && !bmp.isRecycled) {
                memoryCache.put(uriString, bmp)
                saveToDiskCache(appCtx, uriString, bmp)
                return@withContext bmp
            }
            null
        }
        if (fastLoaded != null) return fastLoaded

        // Short debounce so fast flings don't spawn expensive software decoders for offscreen rows
        delay(40L)

        // 2. Native LibVLC / FFmpeg SW fallback for 10-bit HEVC MKV / AV1 / unsupported MediaCodec videos
        return withContext(vlcThumbDispatcher) {
            if (!isActive) return@withContext null
            memoryCache.get(uriString)?.let { return@withContext it }
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
            val vlcBmp = normalizeThumbnailBitmap(loadViaLibVlcSoftware(appCtx, uri))
            if (vlcBmp != null && !vlcBmp.isRecycled) {
                memoryCache.put(uriString, vlcBmp)
                saveToDiskCache(appCtx, uriString, vlcBmp)
            }
            vlcBmp
        }
    }

    private fun normalizeThumbnailBitmap(bmp: Bitmap?): Bitmap? {
        if (bmp == null || bmp.isRecycled) return null
        val w = bmp.width
        val h = bmp.height
        if (w <= THUMB_WIDTH && h <= THUMB_HEIGHT) return bmp
        val scale = minOf(
            THUMB_WIDTH.toFloat() / w.coerceAtLeast(1),
            THUMB_HEIGHT.toFloat() / h.coerceAtLeast(1)
        )
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return runCatching {
            val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
            if (scaled !== bmp) bmp.recycle()
            scaled
        }.getOrElse { bmp }
    }

    @Synchronized
    private fun getOrCreateThumbLibVlc(context: Context): LibVLC? {
        sharedThumbLibVlc?.let { return it }
        return try {
            val options = arrayListOf(
                "--avcodec-hw=none",
                "--avcodec-fast",
                "--avcodec-skiploopfilter=4",
                "--no-audio",
                "--no-spu",
                "--no-stats",
                "--no-osd",
                "--no-sub-autodetect-file",
                "--file-caching=300"
            )
            LibVLC(context.applicationContext, options).also { sharedThumbLibVlc = it }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to init LibVLC thumbnail engine", t)
            null
        }
    }

    private fun loadViaLibVlcSoftware(context: Context, uri: Uri): Bitmap? {
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "http" || scheme == "https") return null // Don't stream remote videos for list thumbs
        val vlc = getOrCreateThumbLibVlc(context) ?: return null

        var media: Media? = null
        var mp: MediaPlayer? = null
        var reader: ImageReader? = null
        val pfd = if (scheme == "content") {
            runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        } else null

        val latch = CountDownLatch(1)
        val capturedBitmap = AtomicReference<Bitmap?>(null)
        val frameCounter = AtomicInteger(0)
        val didSeek = AtomicBoolean(false)
        val finished = AtomicBoolean(false)

        return try {
            media = when (scheme) {
                "content" -> {
                    val fd = pfd?.fileDescriptor ?: return null
                    Media(vlc, fd)
                }
                "file" -> {
                    val path = uri.path
                    if (!path.isNullOrBlank()) Media(vlc, path) else Media(vlc, uri)
                }
                else -> Media(vlc, uri)
            }
            media.setHWDecoderEnabled(false, false)
            media.addOption(":avcodec-hw=none")
            media.addOption(":no-audio")
            media.addOption(":no-spu")

            reader = ImageReader.newInstance(THUMB_WIDTH, THUMB_HEIGHT, PixelFormat.RGBA_8888, 2)
            reader.setOnImageAvailableListener({ imgReader ->
                val image = runCatching { imgReader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                try {
                    if (finished.get()) return@setOnImageAvailableListener
                    val count = frameCounter.incrementAndGet()
                    val bmp = extractBitmapFromRgbaImage(image, THUMB_WIDTH, THUMB_HEIGHT)
                    if (bmp != null) {
                        val darkFrame = isMostlyBlack(bmp)
                        // Keep the latest decoded frame as fallback, and stop immediately once we have a non-black frame
                        val prev = capturedBitmap.getAndSet(bmp)
                        if (prev != null && prev !== bmp && !prev.isRecycled) {
                            prev.recycle()
                        }
                        if (!darkFrame || count >= 6) {
                            finished.set(true)
                            latch.countDown()
                        }
                    }
                } catch (_: Throwable) {
                    // Ignore transient frame copy errors
                } finally {
                    runCatching { image.close() }
                }
            }, imageReaderHandler)

            mp = MediaPlayer(vlc)
            mp.setEventListener { event ->
                when (event.type) {
                    MediaPlayer.Event.Playing -> {
                        if (didSeek.compareAndSet(false, true)) {
                            val len = runCatching { mp.length }.getOrDefault(0L)
                            if (len > 8_000L) {
                                val targetMs = (len * 0.10).toLong().coerceIn(2_500L, 15_000L)
                                runCatching { mp.time = targetMs }
                            }
                        }
                    }
                    MediaPlayer.Event.EncounteredError,
                    MediaPlayer.Event.EndReached -> {
                        finished.set(true)
                        latch.countDown()
                    }
                }
            }

            mp.vlcVout.setVideoSurface(reader.surface, null)
            mp.vlcVout.setWindowSize(THUMB_WIDTH, THUMB_HEIGHT)
            mp.vlcVout.attachViews()
            mp.media = media
            mp.play()

            // Wait up to 3.5 seconds for LibVLC FFmpeg SW decoder to render a frame
            latch.await(3_500L, TimeUnit.MILLISECONDS)
            finished.set(true)
            capturedBitmap.getAndSet(null)
        } catch (t: Throwable) {
            Log.w(TAG, "LibVLC SW thumbnail failed for $uri: ${t.message}")
            capturedBitmap.getAndSet(null)?.let { if (!it.isRecycled) it.recycle() }
            null
        } finally {
            finished.set(true)
            runCatching { mp?.setEventListener(null) }
            runCatching { mp?.stop() }
            runCatching { mp?.vlcVout?.detachViews() }
            runCatching { mp?.release() }
            runCatching { media?.release() }
            runCatching { reader?.close() }
            runCatching { pfd?.close() }
        }
    }

    private fun extractBitmapFromRgbaImage(
        image: android.media.Image,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer ?: return null
        val pixelStride = plane.pixelStride.coerceAtLeast(4)
        val rowStride = plane.rowStride
        val rowPadding = (rowStride - pixelStride * targetWidth).coerceAtLeast(0)
        val paddedWidth = targetWidth + rowPadding / pixelStride
        val rawBmp = Bitmap.createBitmap(paddedWidth, targetHeight, Bitmap.Config.ARGB_8888)
        rawBmp.copyPixelsFromBuffer(buffer)
        return if (paddedWidth != targetWidth) {
            val cropped = Bitmap.createBitmap(rawBmp, 0, 0, targetWidth, targetHeight)
            rawBmp.recycle()
            cropped
        } else {
            rawBmp
        }
    }

    private fun isMostlyBlack(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w < 8 || h < 8) return false
        var brightSamples = 0
        for (xi in 1..3) {
            for (yi in 1..3) {
                val px = bmp.getPixel((w * xi) / 4, (h * yi) / 4)
                val luma = Color.red(px) + Color.green(px) + Color.blue(px)
                if (luma > 42) brightSamples++
            }
        }
        return brightSamples <= 1
    }

    private fun getDiskCacheFile(context: Context, uriString: String): File {
        val dir = File(context.cacheDir, "ms_video_thumbs").apply { if (!exists()) mkdirs() }
        val hash = runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(uriString.toByteArray())
                .take(16)
                .joinToString("") { "%02x".format(it) }
        }.getOrElse { uriString.hashCode().toUInt().toString(16) }
        return File(dir, "$hash.jpg")
    }

    private fun loadFromDiskCache(context: Context, uriString: String): Bitmap? {
        return try {
            val file = getDiskCacheFile(context, uriString)
            if (!file.exists() || file.length() <= 0L) return null
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun saveToDiskCache(context: Context, uriString: String, bitmap: Bitmap) {
        try {
            val file = getDiskCacheFile(context, uriString)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
        } catch (_: Throwable) {
            // Non-fatal cache write failure
        }
    }

    private suspend fun loadViaMediaStoreOrContentResolver(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { runCatching { signal.cancel() } }
                val bmp = runCatching {
                    context.contentResolver.loadThumbnail(uri, Size(THUMB_WIDTH, THUMB_HEIGHT), signal)
                }.getOrNull()
                if (cont.isActive) {
                    cont.resume(bmp)
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val mediaId = runCatching { ContentUris.parseId(uri) }.getOrNull()
            if (mediaId != null && mediaId > 0L) {
                @Suppress("DEPRECATION")
                val thumb = runCatching {
                    MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver,
                        mediaId,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null
                    )
                }.getOrNull()
                if (thumb != null) return thumb
            }
            return null
        }
    }

    private fun loadViaMetadataRetriever(context: Context, uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    THUMB_WIDTH,
                    THUMB_HEIGHT
                )
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun evict(uriString: String) {
        memoryCache.remove(uriString)
    }

    fun clear() {
        memoryCache.evictAll()
    }
}
