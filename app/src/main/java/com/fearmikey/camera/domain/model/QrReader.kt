package com.fearmikey.camera.domain.model

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader

/**
 * QR codes read with ZXing. It reads printed codes that OpenCV finds nothing in (a drink bottle's, on the owner's
 * phone) and light codes on dark; OpenCV in turn reads pale ones better, so CodeDecoder asks both. Not used for
 * product barcodes: there ZXing missed more than OpenCV and now and then gave a wrong number.
 * Works on plain pixels, unit-tested. Any thread.
 */
object QrReader {
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

    /**
     * ZXing reports the centers of the three corner squares. The code reaches further out: 1.4 times for the
     * smallest codes, 1.15 for large ones.
     */
    private const val REACH = 1.3f

    /** The codes in a [width] x [height] picture ([pixels]: ARGB, row by row), dark on light or light on dark. */
    fun read(pixels: IntArray, width: Int, height: Int): List<ScannedCode> {
        val picture = RGBLuminanceSource(width, height, pixels)
        return find(picture, width, height).ifEmpty { find(picture.invert(), width, height) }
    }

    private fun find(picture: LuminanceSource, width: Int, height: Int): List<ScannedCode> {
        val results = try {
            QRCodeMultiReader().decodeMultiple(BinaryBitmap(HybridBinarizer(picture)), hints)
        } catch (e: NotFoundException) {
            return emptyList()
        }
        return results.filter { it.text.isNotBlank() }.distinctBy { it.text }
            .map { ScannedCode(it.text, CodeFormat.QR_CODE, corners(it, width, height)) }
    }

    /** Around the code from the top left, normalized; empty without a position. */
    private fun corners(result: Result, width: Int, height: Int): List<Float> {
        val points = result.resultPoints?.filterNotNull().orEmpty()
        if (points.size < 3) return emptyList()
        val (bottomLeft, topLeft, topRight) = points
        val x = (bottomLeft.x + topRight.x) / 2
        val y = (bottomLeft.y + topRight.y) / 2
        fun out(px: Float, py: Float) = listOf(
            ((x + (px - x) * REACH) / width).coerceIn(0f, 1f), ((y + (py - y) * REACH) / height).coerceIn(0f, 1f),
        )
        return out(topLeft.x, topLeft.y) + out(topRight.x, topRight.y) +
            out(2 * x - topLeft.x, 2 * y - topLeft.y) + out(bottomLeft.x, bottomLeft.y)
    }
}
