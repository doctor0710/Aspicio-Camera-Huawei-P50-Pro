package com.fearmikey.camera.data.engine

import android.media.MediaCodecList
import android.media.MediaFormat
import android.util.Log

/** What the phone's H.265 encoder hardware can do. Software encoders don't count: they can't keep up with a camera. */
object HevcEncoders {
    private const val TAG = "HevcEncoders"

    /** (width, height, fps) -> whether a hardware encoder claims it (MediaCodecList never changes). */
    private val cache = HashMap<Triple<Int, Int, Int>, Boolean>()

    @Synchronized
    fun supports(width: Int, height: Int, fps: Int): Boolean = cache.getOrPut(Triple(width, height, fps)) {
        try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder && info.isHardwareAccelerated &&
                    info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true) } &&
                    runCatching {
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC).videoCapabilities
                            ?.areSizeAndRateSupported(width, height, fps.toDouble()) == true
                    }.getOrDefault(false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't list the HEVC encoders", e)
            false
        }
    }
}
