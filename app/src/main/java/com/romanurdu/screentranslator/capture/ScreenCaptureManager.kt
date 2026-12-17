package com.romanurdu.screentranslator.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed class CaptureOutcome {
    data class Success(val bitmap: Bitmap, val screenWidth: Int, val screenHeight: Int) : CaptureOutcome()
    data object NeedsConsent : CaptureOutcome()
    data class Error(val message: String) : CaptureOutcome()
}

class ScreenCaptureManager(private val context: Context) {

    private val projectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val handlerThread = HandlerThread("ScreenCaptureThread").apply { start() }
    private val captureHandler = Handler(handlerThread.looper)

    @Volatile
    private var mediaProjection: MediaProjection? = null

    @Volatile
    private var projectionActive = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            projectionActive = false
            mediaProjection = null
        }
    }

    fun hasActiveConsent(): Boolean = mediaProjection != null && projectionActive

    fun setMediaProjectionResult(resultCode: Int, data: Intent): Boolean {
        if (resultCode != Activity.RESULT_OK) return false
        releaseProjection()
        return try {
            val projection = projectionManager.getMediaProjection(resultCode, data) ?: return false
            projection.registerCallback(projectionCallback, captureHandler)
            mediaProjection = projection
            projectionActive = true
            true
        } catch (_: SecurityException) {
            projectionActive = false
            mediaProjection = null
            false
        } catch (_: IllegalStateException) {
            projectionActive = false
            mediaProjection = null
            false
        }
    }

    suspend fun captureCurrentScreen(): CaptureOutcome = withContext(Dispatchers.Main) {
        val projection = mediaProjection
        if (projection == null || !projectionActive) {
            return@withContext CaptureOutcome.NeedsConsent
        }

        val (width, height, densityDpi) = getCurrentScreenMetrics()
        if (width <= 0 || height <= 0) {
            return@withContext CaptureOutcome.Error("Invalid screen dimensions")
        }

        var imageReader: ImageReader? = null
        var virtualDisplay: VirtualDisplay? = null

        try {
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            val bitmap = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    var resumed = false
                    reader.setOnImageAvailableListener({ availableReader ->
                        if (resumed) return@setOnImageAvailableListener
                        var image: Image? = null
                        try {
                            image = availableReader.acquireLatestImage()
                            if (image != null) {
                                resumed = true
                                val captured = imageToBitmap(image, width, height)
                                safeResume(continuation, captured)
                            }
                        } catch (_: Exception) {
                            if (!resumed) {
                                resumed = true
                                safeResume(continuation, null)
                            }
                        } finally {
                            image?.close()
                        }
                    }, captureHandler)

                    virtualDisplay = projection.createVirtualDisplay(
                        VIRTUAL_DISPLAY_NAME,
                        width,
                        height,
                        densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        reader.surface,
                        null,
                        captureHandler
                    )

                    continuation.invokeOnCancellation {
                        resumed = true
                    }
                }
            }

            if (bitmap == null) {
                CaptureOutcome.Error("Screen capture timed out. Please try again.")
            } else {
                CaptureOutcome.Success(bitmap, width, height)
            }
        } catch (_: SecurityException) {
            // Android 14+ single-use MediaProjection expired or revoked; request fresh consent.
            releaseProjection()
            CaptureOutcome.NeedsConsent
        } catch (_: IllegalStateException) {
            releaseProjection()
            CaptureOutcome.NeedsConsent
        } catch (e: Exception) {
            CaptureOutcome.Error(e.localizedMessage ?: "Failed to capture screen")
        } finally {
            try {
                virtualDisplay?.release()
            } catch (_: Exception) {
            }
            try {
                imageReader?.setOnImageAvailableListener(null, null)
                imageReader?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun safeResume(continuation: CancellableContinuation<Bitmap?>, bitmap: Bitmap?) {
        if (continuation.isActive) {
            continuation.resume(bitmap)
        }
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width

        val rawBitmap = Bitmap.createBitmap(
            width + rowPadding / pixelStride,
            height,
            Bitmap.Config.ARGB_8888
        )
        rawBitmap.copyPixelsFromBuffer(buffer)

        return if (rowPadding == 0) {
            rawBitmap
        } else {
            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, width, height)
            rawBitmap.recycle()
            cropped
        }
    }

    private fun getCurrentScreenMetrics(): Triple<Int, Int, Int> {
        val densityDpi = context.resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
        }
    }

    fun releaseProjection() {
        projectionActive = false
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
        } catch (_: Exception) {
        }
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    fun destroy() {
        releaseProjection()
        handlerThread.quitSafely()
    }

    companion object {
        private const val VIRTUAL_DISPLAY_NAME = "RomanUrduScreenCapture"
        private const val CAPTURE_TIMEOUT_MS = 2500L
    }
}
