package dev.skydive.agent

import dev.skydive.agent.capture.FrameEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameEncoderSizeTest {
    @Test
    fun downscalesLongEdgeAndKeepsEvenDimensions() {
        val (width, height) = FrameEncoder.targetSize(1080, 2400, 720)
        assertEquals(720, maxOf(width, height))
        assertTrue(width % 2 == 0)
        assertTrue(height % 2 == 0)
    }
}
