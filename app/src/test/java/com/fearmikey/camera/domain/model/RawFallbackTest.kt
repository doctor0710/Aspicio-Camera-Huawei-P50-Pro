package com.fearmikey.camera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawFallbackTest {
    @Test
    fun `asks for RAW everywhere until a photo stalls`() {
        val raw = RawFallback()
        assertFalse(raw.skipsRaw("0", 0.7f))
        assertFalse(raw.skipsRaw("0", 1f))
    }

    @Test
    fun `a stall below 1x covers that camera's whole range below 1x`() {
        val raw = RawFallback()
        raw.stalled("0", 0.70054f)
        assertTrue(raw.skipsRaw("0", 0.7f))
        assertTrue(raw.skipsRaw("0", 0.95f))
    }

    @Test
    fun `1x and other cameras keep RAW`() {
        val raw = RawFallback()
        raw.stalled("0", 0.7f)
        assertFalse(raw.skipsRaw("0", 1f))
        assertFalse(raw.skipsRaw("0", 5f))
        assertFalse(raw.skipsRaw("2", 0.7f))
    }

    @Test
    fun `a stall from 1x on is not remembered`() {
        val raw = RawFallback()
        raw.stalled("0", 1f)
        assertFalse(raw.skipsRaw("0", 1f))
        assertFalse(raw.skipsRaw("0", 0.7f))
    }

    @Test
    fun `a slow shutter gets more time`() {
        assertEquals(RawFallback.WAIT_MS, RawFallback.waitMs(null))
        assertEquals(RawFallback.WAIT_MS + 2_000, RawFallback.waitMs(1_000_000_000L))
    }
}
