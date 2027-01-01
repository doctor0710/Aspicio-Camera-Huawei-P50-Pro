package com.fearmikey.camera.domain.model

/**
 * What to do when the camera takes a RAW + JPEG photo and never delivers it (issue #100: a Sony
 * Xperia 1 V does that at 0.7x, where the main camera zooms out to its ultra wide). The shot is then
 * taken as a JPEG, and later shots there don't ask for RAW again. Pure Kotlin so RawFallbackTest
 * runs on the JVM; not thread-safe on its own (Camera2Provider locks it).
 */
class RawFallback {
    private val stalledBelow1x = mutableSetOf<String>()

    /**
     * Remembers a photo that never came, until the app restarts. Only below 1x, where the camera uses
     * another lens: from 1x on a single miss doesn't say that the next photo fails as well.
     */
    fun stalled(cameraId: String, zoom: Float) {
        if (zoom < 1f) stalledBelow1x += cameraId
    }

    fun skipsRaw(cameraId: String, zoom: Float): Boolean = zoom < 1f && cameraId in stalledBelow1x

    companion object {
        /** Far longer than a phone needs for one JPEG and one RAW file, far shorter than the capture timeout. */
        const val WAIT_MS = 6_000L

        /** How long to wait for the photo, from its request on. [shutterNs]: the shutter time set by hand. */
        fun waitMs(shutterNs: Long?): Long = WAIT_MS + 2 * (shutterNs ?: 0L) / 1_000_000L
    }
}

/** The camera didn't take a RAW + JPEG photo; nothing was saved. A JPEG alone may still work. */
class RawPhotoFailed(message: String) : Exception(message)
