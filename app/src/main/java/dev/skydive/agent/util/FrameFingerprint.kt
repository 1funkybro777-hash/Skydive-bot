package dev.skydive.agent.util

/**
 * Cheap perceptual fingerprint over a downscaled luminance grid.
 * Two frames are treated as unchanged when the Hamming distance is small.
 */
object FrameFingerprint {
    fun fromLuma(luma: IntArray, width: Int, height: Int): Long {
        require(width > 0 && height > 0)
        require(luma.size >= width * height)
        var hash = 1125899906842597L
        val stepX = (width / 8).coerceAtLeast(1)
        val stepY = (height / 8).coerceAtLeast(1)
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val sample = luma[y * width + x] and 0xFF
                hash = hash * 31 + sample
                x += stepX
            }
            y += stepY
        }
        return hash
    }
}
