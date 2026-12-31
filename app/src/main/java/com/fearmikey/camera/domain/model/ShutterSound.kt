package com.fearmikey.camera.domain.model

/**
 * The shutter sound of one photo: played when the camera begins to expose it, not at the touch,
 * because focusing and the flash's metering can take a second (issue #109). Main thread only.
 */
class ShutterSound(private val play: () -> Unit) {
    private var played = false

    /** The exposure began. A shot that is retaken reports it again and stays silent. */
    fun onTaken() {
        if (played) return
        played = true
        play()
    }

    /** The photo is there: sounds now if the camera never reported the exposure. */
    fun onSuccess() = onTaken()
}
