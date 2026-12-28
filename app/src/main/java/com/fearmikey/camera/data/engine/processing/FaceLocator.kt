package com.fearmikey.camera.data.engine.processing

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.media.FaceDetector
import android.util.Log
import com.fearmikey.camera.domain.model.CameraFaceBoxes
import java.nio.ByteBuffer

/**
 * Finds faces with the YuNet network (FaceNet.cpp). Android's own [FaceDetector] is only the fallback
 * for when the model can't be loaded: it scores a steering wheel or a floor mat almost like a face.
 *
 * Returned rectangles are head boxes, normalized to 0..1 relative to the input bitmap.
 */
object FaceLocator {

    const val MODEL_ASSET = "models/face_detection_yunet_2023mar.onnx"
    private const val TAG = "FaceLocator"

    /**
     * YuNet's score from which something is a face. Of 400 portraits (LFW, also darkened) all scored
     * over 0.8; in 42 s of video of a car's interior 3 single frames got over it (a steering wheel).
     * Live boxes therefore need a second find (FaceConfirmation).
     */
    private const val MIN_SCORE = 0.7f

    /** YuNet's box is this many eye distances wide when the face looks at the camera. */
    private const val EYES_PER_BOX_WIDTH = 0.45f

    private const val DETECT_MAX_SIDE = 480

    /** Group shots: faces much smaller than the main one are background people. */
    private const val MIN_RELATIVE_SIZE = 0.45f

    private const val FALLBACK_MAX_FACES = 5
    private const val FALLBACK_CONFIDENCE = 0.508f

    /** Reads the model; null once it was tried. */
    private var loadModel: (() -> ByteBuffer)? = null
    private var modelLoaded = false

    /** Where the model comes from ([MODEL_ASSET] in a direct buffer). Read by the first search. */
    @Synchronized
    fun useModel(load: () -> ByteBuffer) {
        if (!modelLoaded) loadModel = load
    }

    @Synchronized
    private fun modelReady(): Boolean {
        val load = loadModel ?: return modelLoaded
        loadModel = null
        modelLoaded = try {
            NativeVisionBridge.nativeLoadFaceModel(load())
        } catch (e: Exception) {
            Log.w(TAG, "Face detection model not read: ${e.message}")
            false
        }
        Log.i(TAG, if (modelLoaded) "Face detection model loaded" else "Faces come from Android's detector")
        return modelLoaded
    }

    /** Finds the largest face in [source] (see [findFaces]). */
    fun findLargestFace(source: Bitmap, maxSide: Int = DETECT_MAX_SIDE): RectF? =
        findFaces(source, maxSide).firstOrNull()

    /**
     * Finds the faces in [source], largest first, ignoring faces less than half the size of
     * the largest (people in the background). [source] may be any config; it is downscaled
     * to at most [maxSide] to keep detection fast (a larger [maxSide] finds smaller, farther
     * faces at a higher cost). Blocking; any thread.
     */
    fun findFaces(source: Bitmap, maxSide: Int = DETECT_MAX_SIDE): List<RectF> {
        val heads = try {
            if (modelReady()) withNetwork(source, maxSide) else withFramework(source, maxSide)
        } catch (e: Exception) {
            Log.w(TAG, "Face detection failed: ${e.message}")
            return emptyList()
        }
        val largest = heads.maxOfOrNull { it.eye } ?: return emptyList()
        return heads.filter { it.eye >= largest * MIN_RELATIVE_SIZE }.sortedByDescending { it.eye }.map { h ->
            // Expand from the eye midpoint to an approximate head box (shared with the palm
            // timer's camera faces, so both give the same box for the same face).
            val b = CameraFaceBoxes.headBoxFromEyes(h.x, h.y, h.eye, h.width, h.height)
            RectF(b.left, b.top, b.right, b.bottom)
        }
    }

    /** The middle of the eyes and their distance, in pixels of a [width] x [height] picture. */
    private class Head(val x: Float, val y: Float, val eye: Float, val width: Int, val height: Int)

    private fun withNetwork(source: Bitmap, maxSide: Int): List<Head> {
        val argb = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
        val values = try {
            NativeVisionBridge.nativeDetectFaces(argb, maxSide, MIN_SCORE) ?: return emptyList()
        } finally {
            if (argb !== source) argb.recycle()
        }
        // By the box and not the eyes themselves: those move together when the head turns.
        return (0 until values.size / FIELDS).map { i ->
            val v = i * FIELDS
            Head(values[v] + values[v + 2] / 2, values[v + 5], values[v + 2] * EYES_PER_BOX_WIDTH, source.width, source.height)
        }
    }

    private fun withFramework(source: Bitmap, maxSide: Int): List<Head> {
        val scale = maxSide.toFloat() / maxOf(source.width, source.height)
        var w = (source.width * scale.coerceAtMost(1f)).toInt()
        val h = (source.height * scale.coerceAtMost(1f)).toInt()
        if (w % 2 != 0) w -= 1 // FaceDetector requires an even width
        if (w < 16 || h < 16) return emptyList()

        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false)
        if (scaled !== source) scaled.recycle()
        return try {
            val faces = arrayOfNulls<FaceDetector.Face>(FALLBACK_MAX_FACES)
            val count = FaceDetector(w, h, FALLBACK_MAX_FACES).findFaces(rgb565, faces)
            val mid = PointF()
            faces.take(count).filterNotNull().filter { it.confidence() >= FALLBACK_CONFIDENCE }.map { face ->
                face.getMidPoint(mid)
                Head(mid.x, mid.y, face.eyesDistance(), w, h)
            }
        } finally {
            rgb565.recycle()
        }
    }

    /** Values per face from NativeVisionBridge.nativeDetectFaces. */
    private const val FIELDS = 7
}
