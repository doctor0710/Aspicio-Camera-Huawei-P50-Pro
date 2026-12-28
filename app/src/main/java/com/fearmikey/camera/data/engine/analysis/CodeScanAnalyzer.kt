package com.fearmikey.camera.data.engine.analysis

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.camera.view.TransformExperimental
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.camera.view.transform.OutputTransform
import com.fearmikey.camera.domain.model.BarcodeAgreement
import com.fearmikey.camera.domain.model.ScanArea
import com.fearmikey.camera.domain.model.ScannedCode
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One live-scan update.
 *
 * @param codes Codes seen within the last few seconds, in first-seen order (drives the chip).
 * @param inView Texts of the codes found in this very frame (drives the outline overlay).
 * @param transform Maps the upright analysis frame to sensor space; combine it with
 *   PreviewView.outputTransform in a CoordinateTransform to draw outlines on the preview.
 * @param frameWidth Upright analysis frame width that [ScannedCode.corners] are normalized to.
 */
@androidx.annotation.OptIn(TransformExperimental::class)
class CodeScanFrame(
    val codes: List<ScannedCode>,
    val inView: Set<String>,
    val transform: OutputTransform?,
    val frameWidth: Int,
    val frameHeight: Int,
) {
    companion object {
        val EMPTY = CodeScanFrame(emptyList(), emptySet(), null, 0, 0)
    }
}

/**
 * Live QR/barcode scanning on CameraX analysis frames. Frames are decoded on a thread of its own, the newest
 * one whenever the last is done: on the analysis thread the palm timer's networks held it up. Small codes need
 * every pixel, so nothing is scaled down, and every other frame is read as an enlarged [ScanArea] of its middle.
 * Keeps codes "recent" for [CLEAR_AFTER_MS] after they were last seen, and reports a
 * [CodeScanFrame] whenever something is in view or the recent set changes. [close] it when done.
 */
@androidx.annotation.OptIn(TransformExperimental::class)
class CodeScanAnalyzer(private val onUpdate: (CodeScanFrame) -> Unit) : AutoCloseable {
    private class Tracked(var code: ScannedCode, var lastSeen: Long)

    /** An upright frame and what its results need. */
    private class Job(val bitmap: Bitmap, val transform: OutputTransform?, val width: Int, val height: Int)

    // Worker thread only.
    private val agreement = BarcodeAgreement()
    private val recent = LinkedHashMap<String, Tracked>()
    private var hadCodesInView = false
    private var closeUp = false
    private var attempts = 0
    private var paleQr = false

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "CodeScan") }
    private val busy = AtomicBoolean(false)
    @Volatile private var closed = false
    private var lastStart = 0L

    // Analysis rotation is fixed per binding, so the frame->sensor transform is cached.
    private val transformFactory = ImageProxyTransformFactory().apply {
        isUsingCropRect = false // ImageProxy.toBitmap() returns the full buffer
        isUsingRotationDegrees = true // corners are relative to the upright frame
    }
    private var cachedTransform: OutputTransform? = null
    private var cachedKey = 0L

    /** Analysis thread. Only copies the frame. */
    fun processFrame(image: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (closed || now - lastStart < MIN_INTERVAL_MS || !busy.compareAndSet(false, true)) return
        lastStart = now
        val job = try {
            val rotation = image.imageInfo.rotationDegrees
            val rotated = rotation % 180 != 0
            Job(
                image.toUprightBitmap(MAX_SIDE), transformFor(image, rotation),
                if (rotated) image.height else image.width, if (rotated) image.width else image.height,
            )
        } catch (e: Exception) {
            busy.set(false)
            return
        }
        try {
            worker.execute {
                try {
                    if (!closed) scan(job)
                } catch (e: Exception) {
                    Log.w(TAG, "Scan failed: ${e.message}")
                } finally {
                    job.bitmap.recycle()
                    busy.set(false)
                }
            }
        } catch (e: RejectedExecutionException) { // closed meanwhile
            job.bitmap.recycle()
        }
    }

    private fun scan(job: Job) {
        val now = SystemClock.elapsedRealtime()
        // What just worked goes on working: changing over would make the outline flicker.
        if (!hadCodesInView) {
            closeUp = !closeUp
            // An odd number, so it falls on both views in turn.
            paleQr = ++attempts % PALE_QR_EVERY == 0
        }
        val found = agreement.filter(if (closeUp) decodeCloseUp(job.bitmap) else CodeDecoder.decode(job.bitmap, paleQr = paleQr), now)
        for (code in found) {
            val tracked = recent[code.text]
            if (tracked != null) {
                tracked.code = code
                tracked.lastSeen = now
            } else {
                recent[code.text] = Tracked(code, now)
            }
        }
        val expired = recent.values.removeIf { now - it.lastSeen > CLEAR_AFTER_MS }
        // Nothing visible now or before and nothing expired: no update needed.
        if (found.isEmpty() && !hadCodesInView && !expired) return
        hadCodesInView = found.isNotEmpty()
        if (closed) return
        onUpdate(
            CodeScanFrame(
                codes = recent.values.map { it.code },
                inView = found.mapTo(HashSet()) { it.text },
                transform = job.transform,
                frameWidth = job.width,
                frameHeight = job.height,
            )
        )
    }

    /** Codes in the enlarged middle of [frame], with corners in the whole frame. */
    private fun decodeCloseUp(frame: Bitmap): List<ScannedCode> {
        val area = ScanArea.middle(frame.width, frame.height)
        val enlarge = Matrix().apply { setScale(ScanArea.ENLARGE, ScanArea.ENLARGE) }
        val middle = Bitmap.createBitmap(frame, area.left, area.top, area.width, area.height, enlarge, true)
        return try {
            CodeDecoder.decode(middle, paleQr = paleQr).map { it.copy(corners = area.toFrame(it.corners)) }
        } finally {
            if (middle !== frame) middle.recycle()
        }
    }

    /** No more updates, except one that is being delivered right now. */
    override fun close() {
        closed = true
        worker.shutdown()
    }

    private fun transformFor(image: ImageProxy, rotation: Int): OutputTransform? {
        val key = (image.width.toLong() shl 32) or (image.height.toLong() shl 16) or rotation.toLong()
        if (cachedTransform == null || key != cachedKey) {
            cachedTransform = try {
                transformFactory.getOutputTransform(image)
            } catch (e: Exception) {
                null
            }
            cachedKey = key
        }
        return cachedTransform
    }

    private companion object {
        const val TAG = "CodeScanAnalyzer"
        /** Rests a fast phone; a slow one takes longer per frame anyway. */
        const val MIN_INTERVAL_MS = 100L
        /** The whole analysis frame (1280 x 720); only a camera without that size gets scaled. */
        const val MAX_SIDE = 1280
        const val CLEAR_AFTER_MS = 4000L
        const val PALE_QR_EVERY = 5
    }
}
