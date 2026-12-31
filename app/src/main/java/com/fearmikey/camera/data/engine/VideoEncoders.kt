package com.fearmikey.camera.data.engine

import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import com.fearmikey.camera.domain.model.VideoCodec
import com.fearmikey.camera.domain.model.VideoEncodingPolicy

/** The MediaCodec type of a [VideoCodec]. */
val VideoCodec.mimeType: String
    get() = when (this) {
        VideoCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
        VideoCodec.HEVC -> MediaFormat.MIMETYPE_VIDEO_HEVC
        VideoCodec.AV1 -> MediaFormat.MIMETYPE_VIDEO_AV1
    }

/** What the phone's video encoder hardware can do. Software encoders don't count: they can't keep up with a camera. */
object VideoEncoders {
    private const val TAG = "VideoEncoders"

    private data class Query(val codec: VideoCodec, val width: Int, val height: Int, val fps: Int)

    /** Whether a hardware encoder claims it (MediaCodecList never changes). */
    private val cache = HashMap<Query, Boolean>()

    @Synchronized
    fun supports(codec: VideoCodec, width: Int, height: Int, fps: Int): Boolean = cache.getOrPut(Query(codec, width, height, fps)) {
        if (codec == VideoCodec.AV1 && Build.VERSION.SDK_INT < VideoEncodingPolicy.AV1_MIN_SDK) return@getOrPut false
        try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder && info.isHardwareAccelerated &&
                    info.supportedTypes.any { it.equals(codec.mimeType, ignoreCase = true) } &&
                    runCatching {
                        info.getCapabilitiesForType(codec.mimeType).videoCapabilities
                            ?.areSizeAndRateSupported(width, height, fps.toDouble()) == true
                    }.getOrDefault(false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't list the encoders for $codec", e)
            false
        }
    }

    /** The formats Settings lists: H.264, H.265, and AV1 where hardware records it at 1080p30. */
    fun offered(): List<VideoCodec> = VideoCodec.entries.filter {
        it == VideoCodec.H264 || it == VideoCodec.HEVC || supports(it, 1920, 1080, 30)
    }
}
