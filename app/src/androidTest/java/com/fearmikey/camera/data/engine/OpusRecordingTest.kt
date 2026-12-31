package com.fearmikey.camera.data.engine

import android.Manifest
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Records a clip with [recordOpus] and no viewfinder, and reads it back. */
@RunWith(AndroidJUnit4::class)
class OpusRecordingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun soundIsOpusAndAsLongAsTheVideo() {
        assumeTrue(opusEncoderAvailable)
        val context = instrumentation.targetContext
        for (permission in listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        }
        val file = File(context.cacheDir, "opus-test.mp4")
        val provider = ProcessCameraProvider.getInstance(context).get(60, TimeUnit.SECONDS)
        val finished = CountDownLatch(1)
        var error: Throwable? = null
        var failed = false
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.LOWEST))
            .setExecutor(RecorderExecutor.shared)
            .setMicLevelProcessor(MicLevelProcessor({ MicLevelProcessor.Clip(0) }, {}))
            .recordOpus()
            .build()
        val video = VideoCapture.withOutput(recorder)
        try {
            instrumentation.runOnMainSync {
                owner.lifecycle.currentState = Lifecycle.State.RESUMED
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, video)
            }
            val recording = recorder.prepareRecording(context, FileOutputOptions.Builder(file).build())
                .withAudioEnabled()
                .start(Runnable::run) { event ->
                    if (event is VideoRecordEvent.Finalize) {
                        failed = event.hasError()
                        error = event.cause
                        finished.countDown()
                    }
                }
            Thread.sleep(RECORD_MS)
            recording.stop()
            assertTrue("not finished", finished.await(30, TimeUnit.SECONDS))
            assertFalse("recording failed: $error", failed)
            check(file)
        } finally {
            instrumentation.runOnMainSync { provider.unbindAll() }
            file.delete()
        }
    }

    private fun check(file: File) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val tracks = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            val sound = tracks.single { it.getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            val picture = tracks.single { it.getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
            assertEquals(MediaFormat.MIMETYPE_AUDIO_OPUS, sound.getString(MediaFormat.KEY_MIME))
            assertEquals(48_000, sound.getInteger(MediaFormat.KEY_SAMPLE_RATE))
            assertEquals(2, sound.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
            val soundMs = sound.getLong(MediaFormat.KEY_DURATION) / 1000
            val pictureMs = picture.getLong(MediaFormat.KEY_DURATION) / 1000
            Log.i("OpusRecordingTest", "sound $soundMs ms, picture $pictureMs ms")
            assertTrue("sound $soundMs ms, picture $pictureMs ms", soundMs > pictureMs * 0.9)
        } finally {
            extractor.release()
        }
    }

    private companion object {
        const val RECORD_MS = 12_000L
    }
}
