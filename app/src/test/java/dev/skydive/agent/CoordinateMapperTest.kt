package dev.skydive.agent

import dev.skydive.agent.util.CoordinateMapper
import org.junit.Assert.assertEquals
import org.junit.Test

class CoordinateMapperTest {
    @Test
    fun mapsNormalizedCornersOntoScreenPixels() {
        assertEquals(0f, CoordinateMapper.toPixel(0f, 1080), 0.01f)
        assertEquals(1079f, CoordinateMapper.toPixel(1000f, 1080), 0.01f)
        assertEquals(539.5f, CoordinateMapper.toPixel(500f, 1080), 0.01f)
    }

    @Test
    fun clampsOutOfRangeCoordinates() {
        assertEquals(0f, CoordinateMapper.toPixel(-20f, 800), 0.01f)
        assertEquals(799f, CoordinateMapper.toPixel(1400f, 800), 0.01f)
    }

    @Test
    fun roundTripStaysNearOriginalPixel() {
        val pixel = 320f
        val normalized = CoordinateMapper.toNormalized(pixel, 1080)
        assertEquals(pixel, CoordinateMapper.toPixel(normalized, 1080), 0.6f)
    }
}
