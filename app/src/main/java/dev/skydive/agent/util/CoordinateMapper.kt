package dev.skydive.agent.util

/**
 * Maps model coordinates in the 0..1000 range onto screen pixels.
 * Values outside the range are clamped so a bad tool call cannot target off-screen.
 */
object CoordinateMapper {
    const val NORMALIZED_MAX = 1000f

    fun toPixel(normalized: Float, sizePx: Int): Float {
        if (sizePx <= 0) return 0f
        val clamped = normalized.coerceIn(0f, NORMALIZED_MAX)
        val maxIndex = (sizePx - 1).coerceAtLeast(0).toFloat()
        return (clamped / NORMALIZED_MAX) * maxIndex
    }

    fun toNormalized(pixel: Float, sizePx: Int): Float {
        if (sizePx <= 1) return 0f
        val maxIndex = (sizePx - 1).toFloat()
        return ((pixel / maxIndex) * NORMALIZED_MAX).coerceIn(0f, NORMALIZED_MAX)
    }
}
