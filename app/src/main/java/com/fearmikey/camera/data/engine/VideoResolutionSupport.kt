package com.fearmikey.camera.data.engine

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.CamcorderProfile
import android.media.MediaRecorder
import android.util.Log
import com.fearmikey.camera.domain.model.VideoResolution
import com.fearmikey.camera.domain.model.VideoStreamPolicy
import com.fearmikey.camera.domain.model.VideoStreamPolicy.RecorderQuality

/**
 * The resolutions a camera records ([VideoStreamPolicy.videoResolutions]); null = can't be read. Some
 * front cameras stop at 1080p: a Pixel 10 Pro XL's gives apps no 4K size and has no 4K profile.
 */
object VideoResolutionSupport {
    private const val TAG = "VideoResolutionSupport"

    private val PROFILES = mapOf(
        CamcorderProfile.QUALITY_2160P to RecorderQuality.UHD,
        CamcorderProfile.QUALITY_1080P to RecorderQuality.FHD,
        CamcorderProfile.QUALITY_720P to RecorderQuality.HD,
        CamcorderProfile.QUALITY_480P to RecorderQuality.SD,
    )

    fun of(cameraId: String, chars: CameraCharacteristics): Set<VideoResolution>? = runCatching {
        val id = cameraId.toIntOrNull()
        val profiles = PROFILES.filterKeys { id != null && CamcorderProfile.hasProfile(id, it) }.values
        val sizes = chars[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]?.getOutputSizes(MediaRecorder::class.java).orEmpty()
        VideoStreamPolicy.videoResolutions(profiles, sizes.map { it.width to it.height })
    }.getOrElse {
        Log.w(TAG, "Couldn't read the video sizes of camera $cameraId: ${it.message}")
        null
    }

    /** For the settings page: what any camera records, and what the front one does; null = can't be read. */
    data class Phone(val any: Set<VideoResolution>?, val front: Set<VideoResolution>?)

    fun ofPhone(context: Context): Phone = try {
        val manager = context.getSystemService(CameraManager::class.java)
        val each = manager.cameraIdList.map { id ->
            val chars = manager.getCameraCharacteristics(id)
            (chars[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_FRONT) to of(id, chars)
        }
        Phone(
            any = if (each.isEmpty() || each.any { it.second == null }) null else each.flatMap { it.second.orEmpty() }.toSet(),
            front = each.firstOrNull { it.first }?.second,
        )
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read the cameras: ${e.message}")
        Phone(null, null)
    }
}
