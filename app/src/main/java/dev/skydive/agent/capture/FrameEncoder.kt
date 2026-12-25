package dev.skydive.agent.capture

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.Image
import dev.skydive.agent.model.ScreenFrame
import dev.skydive.agent.util.FrameFingerprint
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object FrameEncoder {
    fun encode(
        image: Image,
        screenWidth: Int,
        screenHeight: Int,
        maxEdge: Int,
        jpegQuality: Int,
    ): ScreenFrame {
        val bitmap = imageToBitmap(image)
        try {
            val scaled = scaleDown(bitmap, maxEdge)
            try {
                val jpeg = ByteArrayOutputStream().use { out ->
                    val quality = jpegQuality.coerceIn(30, 90)
                    if (!scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                        error("JPEG compression failed")
                    }
                    out.toByteArray()
                }
                return ScreenFrame(
                    jpeg = jpeg,
                    width = scaled.width,
                    height = scaled.height,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                    capturedAtMs = System.currentTimeMillis(),
                    fingerprint = fingerprint(scaled),
                )
            } finally {
                if (scaled !== bitmap && !scaled.isRecycled) {
                    scaled.recycle()
                }
            }
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    fun targetSize(screenWidth: Int, screenHeight: Int, maxEdge: Int): Pair<Int, Int> {
        val longest = max(screenWidth, screenHeight).coerceAtLeast(1)
        if (longest <= maxEdge) {
            return even(screenWidth) to even(screenHeight)
        }
        val scale = maxEdge.toFloat() / longest.toFloat()
        val width = even((screenWidth * scale).roundToInt().coerceAtLeast(8))
        val height = even((screenHeight * scale).roundToInt().coerceAtLeast(8))
        return width to height
    }

    private fun imageToBitmap(image: Image): Bitmap {
        require(image.format == PixelFormat.RGBA_8888) { "Expected RGBA_8888 frame" }
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val bitmap = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888,
        )
        bitmap.copyPixelsFromBuffer(buffer)
        return if (bitmap.width == image.width) {
            bitmap
        } else {
            val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
            bitmap.recycle()
            cropped
        }
    }

    private fun scaleDown(source: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxEdge) return source
        val scale = maxEdge.toFloat() / longest.toFloat()
        val width = (source.width * scale).roundToInt().coerceAtLeast(8)
        val height = (source.height * scale).roundToInt().coerceAtLeast(8)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun fingerprint(bitmap: Bitmap): Long {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val luma = IntArray(pixels.size)
        for (i in pixels.indices) {
            val color = pixels[i]
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF
            luma[i] = (r * 3 + g * 4 + b) / 8
        }
        return FrameFingerprint.fromLuma(luma, width, height)
    }

    private fun even(value: Int): Int = if (value % 2 == 0) value else value - 1
}
