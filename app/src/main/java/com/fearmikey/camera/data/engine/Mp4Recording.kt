package com.fearmikey.camera.data.engine

import android.annotation.SuppressLint
import android.media.MediaCodecList
import android.media.MediaFormat
import android.util.Log
import androidx.camera.video.MediaSpec
import androidx.camera.video.Recorder
import androidx.camera.video.internal.muxer.Media3MuxerImpl
import androidx.camera.video.internal.muxer.Muxer
import androidx.camera.video.internal.muxer.MuxerFactory
import com.fearmikey.camera.domain.model.OpusHeader
import java.nio.ByteBuffer

/** CameraX's own MP4 writer, with the Opus header corrected ([OpusHeader]): players refuse the file otherwise. */
@SuppressLint("RestrictedApi")
private class OpusMp4Muxer(private val muxer: Muxer = Media3MuxerImpl()) : Muxer by muxer {
    override fun addTrack(format: MediaFormat): Int {
        if (format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_OPUS) {
            val data = format.getByteBuffer("csd-0")?.duplicate()?.let { b -> ByteArray(b.remaining()).also { b.get(it) } }
            val header = data?.let(OpusHeader::forMp4)
            if (header != null) format.setByteBuffer("csd-0", ByteBuffer.wrap(header)) else Log.w("OpusMp4Muxer", "No Opus header to correct")
        }
        return muxer.addTrack(format)
    }
}

/**
 * Records an MP4 file with Opus sound. On its own CameraX 1.7.0 may switch to WebM for
 * Opus, which stores neither rotation nor location. Two of the setters are restricted to
 * CameraX's own libraries, like the hook in MicLevelProcessor.kt.
 */
@SuppressLint("RestrictedApi")
internal fun Recorder.Builder.recordOpus(): Recorder.Builder =
    setOutputFormat(MediaSpec.OUTPUT_FORMAT_MPEG_4)
        .setMuxerFactory(MuxerFactory { OpusMp4Muxer() })
        .setAudioMimeType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        // Without a camera profile for Opus, CameraX would record mono (it falls back to that by itself).
        .setTargetAudioChannelCount(2)
        .setTargetAudioEncodingBitRate(OPUS_BIT_RATE)

private const val OPUS_BIT_RATE = 128_000

/** The phone has an Opus encoder. A software one will do for sound. */
val opusEncoderAvailable: Boolean by lazy {
    runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, ignoreCase = true) }
        }
    }.getOrDefault(false)
}
