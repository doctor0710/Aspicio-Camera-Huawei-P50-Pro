package com.fearmikey.camera.data.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import androidx.camera.video.AudioProcessor
import com.fearmikey.camera.domain.model.SoundWarning
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

@SuppressLint("RestrictedApi")
class MicLevelProcessorTest {

    private var clip = MicLevelProcessor.Clip(0)
    private val warnings = mutableListOf<SoundWarning>()
    private val errors = mutableListOf<Exception>()
    private val format = AudioProcessor.AudioFormat(48000, 1, AudioFormat.ENCODING_PCM_16BIT)

    private fun processor(clip: () -> MicLevelProcessor.Clip = { this.clip }) =
        MicLevelProcessor(clip, { warnings += it }) { _, error -> error?.let { errors += it } }

    private fun buffer(bytes: ByteArray): ByteBuffer =
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { flip() }

    private fun MicLevelProcessor.pass(samples: ShortArray): ShortArray {
        val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        input.asShortBuffer().put(samples)
        queueInput(input)
        assertFalse("all of the input is taken", input.hasRemaining())
        val output = getOutput()
        assertEquals(samples.size * 2, output.remaining())
        assertSame("nothing more to come", AudioProcessor.EMPTY_BUFFER, getOutput())
        return ShortArray(samples.size).also { output.asShortBuffer().get(it) }
    }

    @Test
    fun theFormatStaysAndZeroChangesNothing() {
        val p = processor()
        assertSame(format, p.configure(format))
        val samples = shortArrayOf(Short.MIN_VALUE, -1, 0, 1, 12345, Short.MAX_VALUE)
        assertArrayEquals(samples, p.pass(samples))
    }

    @Test
    fun theNextRecordingGetsItsOwnLevelWithoutConfigure() {
        // CameraX configures the processor once per Recorder, not per recording.
        clip = MicLevelProcessor.Clip(6)
        val p = processor()
        p.configure(format)
        assertArrayEquals(shortArrayOf(1995), p.pass(shortArrayOf(1000)))
        p.flush()
        clip = MicLevelProcessor.Clip(-6)
        assertArrayEquals(shortArrayOf(501), p.pass(shortArrayOf(1000)))
    }

    @Test
    fun theNextRecordingWarnsAgain() {
        val p = processor()
        p.configure(format)
        val clipped = ShortArray(10) { Short.MAX_VALUE }
        p.pass(clipped)
        p.pass(clipped)
        assertEquals(listOf(SoundWarning.INPUT_CLIPPED), warnings)
        clip = MicLevelProcessor.Clip(0)
        p.pass(clipped)
        assertEquals(listOf(SoundWarning.INPUT_CLIPPED, SoundWarning.INPUT_CLIPPED), warnings)
    }

    @Test
    fun aLateResetOfThePreviousSourceDoesNotTouchTheNextOne() {
        clip = MicLevelProcessor.Clip(6)
        val p = processor()
        p.configure(format)
        p.reset()
        assertArrayEquals(shortArrayOf(1995), p.pass(shortArrayOf(1000)))
    }

    @Test
    fun emptyInputGivesEmptyOutput() {
        val p = processor()
        p.configure(format)
        p.queueInput(AudioProcessor.EMPTY_BUFFER)
        assertFalse(p.getOutput().hasRemaining())
    }

    @Test
    fun unexpectedInputPassesUnchanged() {
        clip = MicLevelProcessor.Clip(6)
        // Never configured, and a format the app doesn't know.
        assertArrayEquals(shortArrayOf(1000), processor().pass(shortArrayOf(1000)))
        val float = processor()
        float.configure(AudioProcessor.AudioFormat(48000, 1, AudioFormat.ENCODING_PCM_FLOAT))
        assertArrayEquals(shortArrayOf(1000), float.pass(shortArrayOf(1000)))
        // Half a sample at the end.
        val p = processor()
        p.configure(format)
        p.queueInput(buffer(byteArrayOf(0, 0, 7)))
        val output = p.getOutput()
        assertEquals(3, output.remaining())
        assertEquals(7, output.get(2).toInt())
    }

    @Test
    fun aFailurePassesTheSoundUnchangedAndIsNotThrown() {
        val p = processor { error("broken") }
        p.configure(format)
        val samples = shortArrayOf(5, -6, 7)
        assertArrayEquals(samples, p.pass(samples))
        assertArrayEquals(samples, p.pass(samples))
        assertTrue(errors.isNotEmpty())
    }
}
