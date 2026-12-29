package com.fearmikey.camera.data.engine

import com.fearmikey.camera.data.engine.CaptureSilencer.Capture
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureSilencerTest {
    private val calls = mutableListOf<Pair<String, Boolean>>()
    private val silencer = CaptureSilencer<String>({ it.run() }) { camera, mute -> calls += camera to mute }

    @Test
    fun mutesOnlyDuringTheCapture() {
        silencer.opened("a")
        assertEquals(emptyList<Pair<String, Boolean>>(), calls)
        silencer.begin(Capture.PHOTO)
        silencer.end(Capture.PHOTO)
        assertEquals(listOf("a" to true, "a" to false), calls)
    }

    @Test
    fun snapshotDoesNotUnmuteTheRecording() {
        silencer.opened("a")
        silencer.begin(Capture.RECORDING)
        silencer.begin(Capture.PHOTO)
        silencer.end(Capture.PHOTO)
        assertEquals(listOf("a" to true), calls)
        silencer.end(Capture.RECORDING)
        assertEquals(listOf("a" to true, "a" to false), calls)
    }

    @Test
    fun overlappingBurstPhotosStayMutedUntilTheLast() {
        silencer.opened("a")
        repeat(3) { silencer.begin(Capture.PHOTO) }
        repeat(2) { silencer.end(Capture.PHOTO) }
        assertEquals(listOf("a" to true), calls)
        silencer.end(Capture.PHOTO)
        assertEquals("a" to false, calls.last())
    }

    @Test
    fun endWithoutBeginChangesNothing() {
        silencer.opened("a")
        silencer.end(Capture.PHOTO)
        silencer.begin(Capture.PHOTO)
        assertEquals(listOf("a" to true), calls)
    }

    @Test
    fun cameraReopenedDuringACaptureIsMutedAgain() {
        silencer.opened("a")
        silencer.begin(Capture.RECORDING)
        silencer.closed("a")
        silencer.opened("b")
        assertEquals(listOf("a" to true, "b" to true), calls)
    }

    @Test
    fun lateCloseOfTheOldCameraKeepsTheNewOne() {
        silencer.opened("a")
        silencer.opened("b")
        silencer.closed("a")
        silencer.begin(Capture.PHOTO)
        assertEquals(listOf("b" to true), calls)
    }
}
