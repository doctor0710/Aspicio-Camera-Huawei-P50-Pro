package com.fearmikey.camera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanAreaTest {
    @Test
    fun cornersComeBackInTheWholeFrame() {
        val area = ScanArea.middle(720, 1280)
        assertEquals(504, area.width)
        assertEquals(604, area.height)
        val c = area.toFrame(listOf(0f, 0f, 1f, 0f, 1f, 1f, 0.5f, 0.5f))
        val expected = listOf(108 / 720f, 338 / 1280f, 612 / 720f, 338 / 1280f, 612 / 720f, 942 / 1280f, 0.5f, 0.5f)
        c.zip(expected).forEach { (a, b) -> assertEquals(b, a, 0.001f) }
    }

    @Test
    fun aWideFrameKeepsTheAreaInside() {
        val area = ScanArea.middle(1280, 720)
        assertTrue(area.top >= 0 && area.top + area.height <= 720 && area.left + area.width <= 1280)
    }
}
