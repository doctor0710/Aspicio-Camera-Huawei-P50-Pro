package com.fearmikey.camera.data.engine

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import android.util.Range
import com.fearmikey.camera.domain.model.LensVideoStream
import com.fearmikey.camera.domain.model.UnlistedFps60
import com.fearmikey.camera.domain.model.VideoResolution
import com.fearmikey.camera.domain.model.VideoStreamPolicy

/** The video resolutions a camera offers 60 fps at ([VideoStreamPolicy.fps60Resolutions]); null = can't be read. */
object FrameRateSupport {
    private const val TAG = "FrameRateSupport"

    /** Resolutions this phone's camera does 60 fps at without listing it ([UnlistedFps60]). */
    fun unlisted(cameraId: String): Set<VideoResolution> =
        UnlistedFps60.resolutions(Build.MANUFACTURER, Build.DEVICE, cameraId)

    fun of(cameraId: String, aeRanges: Array<Range<Int>>?, map: StreamConfigurationMap?): Set<VideoResolution>? {
        if (aeRanges == null || map == null) return null
        return runCatching {
            VideoStreamPolicy.fps60Resolutions(
                aeRanges.map { VideoStreamPolicy.FpsRange(it.lower, it.upper) },
                map.getOutputSizes(MediaRecorder::class.java).orEmpty().map {
                    LensVideoStream(it.width, it.height, map.getOutputMinFrameDuration(MediaRecorder::class.java, it))
                },
            ) + unlisted(cameraId)
        }.getOrElse {
            Log.w(TAG, "Couldn't read the video frame rates: ${it.message}")
            null
        }
    }

    fun of(cameraId: String, chars: CameraCharacteristics): Set<VideoResolution>? = of(
        cameraId,
        chars[CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES],
        chars[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP],
    )

    /** What any of the phone's cameras offers, for the settings page, which belongs to no camera. */
    fun ofAnyCamera(context: Context): Set<VideoResolution>? = try {
        val manager = context.getSystemService(CameraManager::class.java)
        val each = manager.cameraIdList.map { of(it, manager.getCameraCharacteristics(it)) }
        if (each.isEmpty() || each.any { it == null }) null else each.filterNotNull().flatten().toSet()
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read the cameras: ${e.message}")
        null
    }
}
