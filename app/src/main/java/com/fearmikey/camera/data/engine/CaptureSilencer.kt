package com.fearmikey.camera.data.engine

import android.hardware.camera2.CameraDevice
import android.util.Log
import java.util.concurrent.Executor

/**
 * Keeps notifications, calls and alarms from sounding or vibrating while a photo is taken or a
 * video recorded: their sound ends up in the video and the vibration shakes the phone. They still
 * arrive. Android does the muting ([CameraDevice.setCameraAudioRestriction]: no permission needed,
 * media and the app's own sounds stay) and ends it by itself when the camera closes.
 *
 * This class is for a camera that stays open between captures (CameraX): it mutes from the first
 * [begin] to the last [end]. A camera opened for one capture (Camera2) is muted with [mute].
 * Any thread. [set] mutes (true) or unmutes a camera; it runs on [executor], one call at a time,
 * because it can wait for the camera.
 */
class CaptureSilencer<D : Any>(private val executor: Executor, private val set: (D, Boolean) -> Unit) {

    enum class Capture { PHOTO, RECORDING, PANORAMA }

    private val running = HashMap<Capture, Int>()
    private var device: D? = null
    /** What [device] was last asked for. */
    private var muted = false

    @Synchronized
    fun opened(camera: D) {
        device = camera
        muted = false
        update()
    }

    @Synchronized
    fun closed(camera: D) {
        if (device === camera) device = null
    }

    /** Captures of one kind may overlap (a burst's photos): each needs its own [end]. */
    @Synchronized
    fun begin(capture: Capture) {
        running[capture] = (running[capture] ?: 0) + 1
        update()
    }

    /** Does nothing when no [capture] is running. */
    @Synchronized
    fun end(capture: Capture) {
        val left = (running[capture] ?: return) - 1
        if (left > 0) running[capture] = left else running.remove(capture)
        update()
    }

    private fun update() {
        val camera = device ?: return
        val wanted = running.isNotEmpty()
        if (wanted == muted) return
        muted = wanted
        executor.execute { set(camera, wanted) }
    }

    companion object {
        private const val TAG = "CaptureSilencer"

        /**
         * Mutes until [camera] closes. [vibrationOnly]: for captures without sound that can run for
         * hours (Astro, Time lapse), so that an alarm still rings.
         */
        fun mute(camera: CameraDevice, vibrationOnly: Boolean = false) = restrict(
            camera,
            if (vibrationOnly) CameraDevice.AUDIO_RESTRICTION_VIBRATION else CameraDevice.AUDIO_RESTRICTION_VIBRATION_SOUND,
        )

        fun unmute(camera: CameraDevice) = restrict(camera, CameraDevice.AUDIO_RESTRICTION_NONE)

        /** Never costs the capture: a camera that is gone or refuses is only logged. */
        private fun restrict(camera: CameraDevice, mode: Int) {
            try {
                camera.cameraAudioRestriction = mode
                Log.i(TAG, "Camera ${camera.id}: audio restriction $mode")
            } catch (e: Exception) {
                Log.w(TAG, "Camera ${camera.id}: audio restriction $mode not set: ${e.message}")
            }
        }
    }
}
