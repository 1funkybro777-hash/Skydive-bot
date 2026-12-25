package dev.skydive.agent.capture

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager
import dev.skydive.agent.model.ScreenFrame
import dev.skydive.agent.util.AgentLog
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class ScreenCaptureSession(
    context: Context,
    private val resultCode: Int,
    private val resultData: Intent,
    private val maxFrameEdge: Int,
    private val jpegQuality: Int,
    captureFps: Float,
    private val onProjectionStopped: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val running = AtomicBoolean(false)
    private val latest = AtomicReference<ScreenFrame?>(null)
    private val lastEncodedAtMs = AtomicLong(0L)
    private val minFrameIntervalMs = (1000f / captureFps.coerceIn(0.2f, 2f)).toLong().coerceAtLeast(400L)

    private var handlerThread: HandlerThread? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var densityDpi = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopInternal(notify = true)
        }
    }

    @Synchronized
    fun start() {
        if (!running.compareAndSet(false, true)) return
        val metrics = displayMetrics()
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        densityDpi = metrics.densityDpi

        val thread = HandlerThread("skydive-capture").also { it.start() }
        handlerThread = thread
        val captureHandler = Handler(thread.looper)

        val manager = appContext.getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = manager.getMediaProjection(resultCode, resultData)
        if (mediaProjection == null) {
            running.set(false)
            error("MediaProjection token was rejected")
        }
        projection = mediaProjection
        mediaProjection.registerCallback(projectionCallback, captureHandler)

        val (width, height) = FrameEncoder.targetSize(screenWidth, screenHeight, maxFrameEdge)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ source ->
            val image = try {
                source.acquireLatestImage()
            } catch (error: Exception) {
                AgentLog.warn("Failed to acquire screen frame", error)
                null
            } ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                val previous = lastEncodedAtMs.get()
                if (running.get() && now - previous >= minFrameIntervalMs && lastEncodedAtMs.compareAndSet(previous, now)) {
                    latest.set(
                        FrameEncoder.encode(
                            image = image,
                            screenWidth = screenWidth,
                            screenHeight = screenHeight,
                            maxEdge = maxFrameEdge,
                            jpegQuality = jpegQuality,
                        ),
                    )
                }
            } catch (error: Exception) {
                AgentLog.warn("Failed to encode screen frame", error)
            } finally {
                image.close()
            }
        }, captureHandler)

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "skydive-display",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            captureHandler,
        )
    }

    fun latestFrame(): ScreenFrame? = latest.get()

    fun screenSize(): Pair<Int, Int> = screenWidth to screenHeight

    @Synchronized
    fun stop() {
        stopInternal(notify = false)
    }

    private fun stopInternal(notify: Boolean) {
        if (!running.getAndSet(false) && projection == null) return
        releaseQuietly("image listener") { imageReader?.setOnImageAvailableListener(null, null) }
        releaseQuietly("virtual display") { virtualDisplay?.release() }
        virtualDisplay = null
        releaseQuietly("image reader") { imageReader?.close() }
        imageReader = null
        releaseQuietly("projection callback") { projection?.unregisterCallback(projectionCallback) }
        releaseQuietly("projection") { projection?.stop() }
        projection = null
        latest.set(null)
        handlerThread?.quitSafely()
        handlerThread = null
        if (notify) {
            onProjectionStopped()
        }
    }

    private fun releaseQuietly(label: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Exception) {
            AgentLog.warn("Capture cleanup failed for $label", error)
        }
    }

    private fun displayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        val windowManager = appContext.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = appContext.resources.displayMetrics.densityDpi
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
        }
        return metrics
    }
}
