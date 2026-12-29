package com.fearmikey.camera.domain.model

import com.fearmikey.camera.domain.model.ShutterSlide.Press
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BurstCaptureTest {
    @Test
    fun takesOnlyAFewAtATime() {
        val burst = BurstCapture(maxOpen = 2)
        assertTrue(burst.takeNext())
        burst.onTaken()
        assertTrue(burst.takeNext())
        burst.onTaken()
        assertFalse(burst.takeNext())
        burst.onSaved()
        assertTrue(burst.takeNext())
        assertEquals(3, burst.requested)
    }

    @Test
    fun asksForTheNextPhotoOnlyOnceTheLastIsTaken() {
        val burst = BurstCapture()
        assertTrue(burst.takeNext())
        assertFalse(burst.takeNext())
        burst.onTaken()
        assertTrue(burst.takeNext())
        // Saving an earlier photo doesn't change that.
        burst.onSaved()
        assertFalse(burst.takeNext())
    }

    @Test
    fun stop_waitsForThePhotosOnTheirWay() {
        val burst = BurstCapture(maxOpen = 2)
        burst.takeNext()
        burst.onTaken()
        burst.takeNext()
        burst.stop()
        assertFalse(burst.finished)
        burst.onSaved()
        assertFalse(burst.takeNext())
        assertFalse(burst.finished)
        burst.onFailed()
        assertTrue(burst.finished)
        assertEquals(1, burst.saved)
        assertEquals(1, burst.failed)
    }

    @Test
    fun endsByItselfAtTheLimit() {
        val burst = BurstCapture(maxOpen = 1, maxShots = 3)
        repeat(3) {
            assertFalse(burst.finished)
            assertTrue(burst.takeNext())
            burst.onSaved()
        }
        assertFalse(burst.takeNext())
        assertTrue(burst.finished)
    }

    @Test
    fun endsWhenTheCameraKeepsFailing() {
        val burst = BurstCapture(maxOpen = 1)
        burst.takeNext()
        burst.onFailed()
        burst.takeNext()
        burst.onSaved()
        repeat(BurstCapture.MAX_FAILURES) {
            assertTrue(burst.takeNext())
            burst.onFailed()
        }
        assertFalse(burst.takeNext())
        assertTrue(burst.finished)
    }

    @Test
    fun slideToTheLeft_startsABurst() {
        assertEquals(Press.BURST, ShutterSlide.decide(-30f, 5f, 80, 300))
        assertEquals(Press.UNDECIDED, ShutterSlide.decide(-10f, 0f, 80, 300))
        // Other directions and mostly vertical moves don't.
        assertEquals(Press.UNDECIDED, ShutterSlide.decide(40f, 0f, 80, 300))
        assertEquals(Press.UNDECIDED, ShutterSlide.decide(-30f, 50f, 80, 300))
    }

    @Test
    fun holdingStill_isAHold_andASlowSlideGetsMoreTime() {
        assertEquals(Press.HOLD, ShutterSlide.decide(-2f, 1f, 300, 300))
        assertEquals(Press.UNDECIDED, ShutterSlide.decide(-12f, 1f, 400, 300))
        assertEquals(Press.BURST, ShutterSlide.decide(-29f, 1f, 500, 300))
        assertEquals(Press.HOLD, ShutterSlide.decide(-12f, 1f, 600, 300))
    }
}
