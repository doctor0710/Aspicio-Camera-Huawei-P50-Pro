package com.fearmikey.camera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BarcodeAgreementTest {
    private val nothing = emptyList<ScannedCode>()
    private fun ean(text: String) = ScannedCode(text, CodeFormat.UPC_A)

    @Test
    fun aNumberReadOnce_isNotShown() {
        val a = BarcodeAgreement()
        assertEquals(nothing, a.filter(listOf(ean("187188111121")), 0))
        assertEquals(nothing, a.filter(nothing, 130))
        assertEquals(nothing, a.filter(listOf(ean("036000291452")), 260))
    }

    @Test
    fun theSameNumberTwice_isShown_alsoWithAMissBetween() {
        val a = BarcodeAgreement()
        val code = listOf(ean("036000291452"))
        assertEquals(nothing, a.filter(code, 0))
        a.filter(nothing, 130)
        assertEquals(code, a.filter(code, 260))
        assertEquals(code, a.filter(code, 390))
    }

    @Test
    fun tooFarApart_startsAgain() {
        val a = BarcodeAgreement()
        val code = listOf(ean("036000291452"))
        a.filter(code, 0)
        assertEquals(nothing, a.filter(code, 2500))
        assertEquals(code, a.filter(code, 2630))
    }

    @Test
    fun shortNumbers_needAThirdRead() {
        val a = BarcodeAgreement()
        val code = listOf(ScannedCode("60821799", CodeFormat.EAN_8))
        assertEquals(nothing, a.filter(code, 0))
        assertEquals(nothing, a.filter(code, 100))
        assertEquals(code, a.filter(code, 200))
    }

    @Test
    fun qrCodes_countAtOnce() {
        val qr = listOf(ScannedCode("https://example.com", CodeFormat.QR_CODE))
        assertEquals(qr, BarcodeAgreement().filter(qr, 0))
    }
}
