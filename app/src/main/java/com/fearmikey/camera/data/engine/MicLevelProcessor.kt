package com.fearmikey.camera.data.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.util.Log
import androidx.camera.video.AudioProcessor
import androidx.camera.video.Recorder
import com.fearmikey.camera.domain.model.MicGain
import com.fearmikey.camera.domain.model.SoundWarning
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Puts [MicGain] between the microphone and CameraX's audio encoder.
 *
 * CameraX 1.7.0 has this hook but still restricts it to its own libraries; 1.8 makes it public
 * (AudioProcessor, Recorder.Builder.setAudioProcessors, marked experimental). This file is the only
 * place that uses it: with the update to 1.8, replace the suppression by the opt-in, and check that
 * the interface is still the same.
 *
 * CameraX records a clip without sound when a processor throws, so nothing here may: whatever goes
 * wrong, the microphone's sound passes unchanged.
 *
 * CameraX calls [configure] only for the first recording of a Recorder and keeps the processor
 * running for the next ones, so a new recording is told by [clip] being another object.
 *
 * @param clip the level of the recording that runs or starts; read on the audio thread.
 * @param onWarning called on the audio thread when what to show changes.
 */
@SuppressLint("RestrictedApi")
internal class MicLevelProcessor(
    private val clip: () -> Clip,
    private val onWarning: (SoundWarning) -> Unit,
    private val log: (String, Exception?) -> Unit = { text, error -> if (error == null) Log.i(TAG, text) else Log.e(TAG, text, error) },
) : AudioProcessor {
    /** One recording and its Mic level; compared by identity. */
    class Clip(val gainDb: Int)

    /** What the sound comes in; null when it isn't 16-bit, which is then passed through. */
    @Volatile private var format: AudioProcessor.AudioFormat? = null
    private var gainFor: Clip? = null
    private var gainFormat: AudioProcessor.AudioFormat? = null
    /** Null = pass the sound through. */
    private var gain: MicGain? = null
    private var shown = SoundWarning.NONE
    private var samplesIn = ShortArray(0)
    private var samplesOut = ShortArray(0)
    private var buffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var output: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        format = inputAudioFormat.takeIf { it.encoding == AudioFormat.ENCODING_PCM_16BIT }
        return inputAudioFormat
    }

    /** The running recording's [MicGain], a new one when another recording has started. */
    private fun currentGain(): MicGain? {
        val clip = clip()
        val format = format
        if (clip !== gainFor || format !== gainFormat) {
            gainFor = clip
            gainFormat = format
            shown = SoundWarning.NONE
            gain = format?.let { MicGain(it.sampleRate, it.channelCount, clip.gainDb) }
            log("Mic level: ${clip.gainDb} dB, $format", null)
        }
        return gain
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        output = AudioProcessor.EMPTY_BUFFER
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (buffer.capacity() < bytes) buffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        // The unchanged sound first: it stays when there is nothing to do or something goes wrong.
        buffer.clear()
        buffer.put(inputBuffer)
        buffer.flip()
        output = buffer
        try {
            val gain = currentGain() ?: return
            val count = bytes / 2
            if (samplesIn.size < count) {
                samplesIn = ShortArray(count)
                samplesOut = ShortArray(count)
            }
            buffer.asShortBuffer().get(samplesIn, 0, count)
            gain.process(samplesIn, samplesOut, count)
            buffer.asShortBuffer().put(samplesOut, 0, count)
            val warning = gain.warning
            if (warning != shown) {
                shown = warning
                onWarning(warning)
            }
        } catch (e: Exception) {
            log("Mic level: failed, recording the sound unchanged", e)
            // For the rest of this recording.
            gain = null
            restore(inputBuffer, bytes)
        }
    }

    /** The input once more, unchanged, after it was read. */
    private fun restore(inputBuffer: ByteBuffer, bytes: Int) {
        val again = inputBuffer.duplicate()
        again.position(inputBuffer.position() - bytes)
        buffer.clear()
        buffer.put(again)
        buffer.flip()
    }

    override fun getOutput(): ByteBuffer = output.also { output = AudioProcessor.EMPTY_BUFFER }

    override fun flush() {
        output = AudioProcessor.EMPTY_BUFFER
    }

    /**
     * Nothing to release. CameraX may call this for a released audio source while [configure] runs
     * for the next one on another thread, so it must not touch what that one has just set up.
     */
    override fun reset() = Unit

    private companion object {
        const val TAG = "MicLevelProcessor"
    }
}

/** Records through [processor]. */
@SuppressLint("RestrictedApi")
internal fun Recorder.Builder.setMicLevelProcessor(processor: MicLevelProcessor): Recorder.Builder =
    setAudioProcessors(listOf(processor))
