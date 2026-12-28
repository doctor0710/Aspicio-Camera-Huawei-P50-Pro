package com.fearmikey.camera.data.engine.analysis

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicLong

/**
 * How long the live scanner takes to report a code. Frames: folders scan_<name> in the app's external files
 * dir, each with upright 720 x 1280 pictures of one code as the hand moves; none are in the repo, and without
 * any the test does nothing. Goes on for two seconds after the first report, to see wrong ones too. Logs "CodeScanTiming: ..." per folder, alone and with another analyzer holding the
 * analysis thread for 60 ms a frame, as the palm timer does.
 */
@RunWith(AndroidJUnit4::class)
class CodeScanAnalyzerTest {
    private fun frame(buffer: Bitmap): ImageProxy {
        val info = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ImageInfo::class.java)) { _, m, _ ->
            when (m.name) {
                "getRotationDegrees" -> 90
                "getTimestamp" -> 0L
                "getSensorToBufferTransformMatrix" -> Matrix()
                else -> null
            }
        } as ImageInfo
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ImageProxy::class.java)) { _, m, _ ->
            when (m.name) {
                "toBitmap" -> buffer.copy(Bitmap.Config.ARGB_8888, false)
                "getImageInfo" -> info
                "getWidth" -> buffer.width
                "getHeight" -> buffer.height
                else -> null
            }
        } as ImageProxy
    }

    @Test
    fun timeToFirstReport() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null) ?: return
        for (set in dir.listFiles { f: File -> f.name.startsWith("scan_") }.orEmpty().sorted()) {
            val frames = set.listFiles()!!.sorted().map { f ->
                val up = BitmapFactory.decodeFile(f.path)
                frame(Bitmap.createBitmap(up, 0, 0, up.width, up.height, Matrix().apply { postRotate(-90f) }, true))
            }
            for (loadMs in listOf(0L, 60L)) {
                val first = AtomicLong(0)
                val texts = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
                val analyzer = CodeScanAnalyzer { frame ->
                    if (frame.codes.isNotEmpty()) first.compareAndSet(0, SystemClock.elapsedRealtime())
                    frame.codes.mapTo(texts) { it.text }
                }
                val start = SystemClock.elapsedRealtime()
                var i = 0
                while (SystemClock.elapsedRealtime() - (if (first.get() == 0L) start + 6000 else first.get()) < 2000) {
                    val t = SystemClock.elapsedRealtime()
                    analyzer.processFrame(frames[i++ % frames.size])
                    if (loadMs > 0) Thread.sleep(loadMs)
                    Thread.sleep((33 - (SystemClock.elapsedRealtime() - t)).coerceAtLeast(0))
                }
                (analyzer as? AutoCloseable)?.close()
                Log.i("CodeScanTiming", "CodeScanTiming: ${set.name} load $loadMs ms: ${if (first.get() == 0L) "never" else "${first.get() - start} ms"} $texts")
            }
        }
    }
}
