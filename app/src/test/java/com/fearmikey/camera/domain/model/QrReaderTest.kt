package com.fearmikey.camera.domain.model

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrReaderTest {
    private val width = 720
    private val height = 640
    private val dark = 0xFF202020.toInt()
    private val light = 0xFFE0E0E0.toInt()

    private fun picture(ground: Int) = IntArray(width * height) { ground }

    /** Draws a code of [text], [size] pixels wide with its margin, at [left], [top]. */
    private fun IntArray.draw(text: String, left: Int, top: Int, size: Int, ink: Int = dark, paper: Int = light) = apply {
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        for (y in 0 until size) for (x in 0 until size) this[(top + y) * width + left + x] = if (code[x, y]) ink else paper
    }

    @Test
    fun readsACode_andSaysWhereItIs() {
        val code = QrReader.read(picture(0xFF808080.toInt()).draw("https://example.com/a?b=1", 300, 200, 240), width, height).single()
        assertEquals("https://example.com/a?b=1", code.text)
        assertEquals(CodeFormat.QR_CODE, code.format)
        val x = code.corners.filterIndexed { i, _ -> i % 2 == 0 }.map { it * width }
        val y = code.corners.filterIndexed { i, _ -> i % 2 == 1 }.map { it * height }
        assertEquals(420f, x.average().toFloat(), 4f)
        assertEquals(320f, y.average().toFloat(), 4f)
        // Top left, top right, bottom right, bottom left; inside the white margin.
        assertTrue(x[0] < x[1] && x[3] < x[2] && y[0] < y[3] && y[1] < y[2])
        assertTrue(x.min() > 300 && x.max() < 540 && x.max() - x.min() > 150)
    }

    @Test
    fun readsLightOnDark() {
        val code = QrReader.read(picture(dark).draw("light", 100, 100, 260, ink = light, paper = dark), width, height)
        assertEquals(listOf("light"), code.map { it.text })
    }

    @Test
    fun readsSeveral_andKeepsOtherAlphabets() {
        val codes = QrReader.read(picture(light).draw("one", 20, 40, 260).draw("Gr\u00fc\u00dfe \u4f60\u597d", 400, 320, 260), width, height)
        assertEquals(setOf("one", "Gr\u00fc\u00dfe \u4f60\u597d"), codes.map { it.text }.toSet())
    }

    @Test
    fun findsNothingWhereThereIsNothing() {
        assertEquals(emptyList<ScannedCode>(), QrReader.read(picture(light), width, height))
        val stripes = IntArray(width * height) { if (it % width / 9 % 2 == 0) dark else light }
        assertEquals(emptyList<ScannedCode>(), QrReader.read(stripes, width, height))
    }
}
