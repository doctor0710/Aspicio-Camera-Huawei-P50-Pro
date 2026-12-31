package com.fearmikey.camera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ShutterSoundTest {
    private var plays = 0
    private val sound = ShutterSound { plays++ }

    @Test
    fun `silent until the exposure begins`() {
        assertEquals(0, plays)
        sound.onTaken()
        assertEquals(1, plays)
    }

    @Test
    fun `sounds once when the shot is retaken`() {
        sound.onTaken()
        sound.onTaken()
        sound.onSuccess()
        assertEquals(1, plays)
    }

    @Test
    fun `sounds with the photo when the exposure was never reported`() {
        sound.onSuccess()
        assertEquals(1, plays)
    }
}
