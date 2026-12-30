package com.fearmikey.camera.domain.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpusHeaderTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private val magic = "OpusHead".toByteArray()

    // Version 1, stereo, 312 samples pre-skip, 48000 Hz, no gain, family 0; low byte first.
    private val ogg = magic + bytes(1, 2, 0x38, 0x01, 0x80, 0xBB, 0, 0, 0, 0, 0)
    // 257 samples: the same in either byte order.
    private val mp4 = magic + bytes(0, 2, 0x01, 0x01, 0, 0, 0xBB, 0x80, 0, 0, 0)

    @Test
    fun turnsOggsHeaderIntoMp4s() = assertArrayEquals(mp4, OpusHeader.forMp4(ogg))

    @Test
    fun findsTheHeaderInAndroidsBlock() {
        val block = "AOPUSHDR".toByteArray() + bytes(19, 0, 0, 0, 0, 0, 0, 0) + ogg + "AOPUSDLY".toByteArray() + ByteArray(16)
        assertArrayEquals(mp4, OpusHeader.forMp4(block))
    }

    @Test
    fun keepsTheChannelTable() {
        val table = bytes(1, 1, 0, 1)
        assertArrayEquals(
            mp4.copyOf(18) + bytes(1) + table,
            OpusHeader.forMp4(ogg.copyOf(18) + bytes(1) + table),
        )
    }

    @Test
    fun preSkipReadsTheSameInEitherByteOrder() {
        for (samples in listOf(0, 1, 120, 312, 3840, 65535)) {
            val n = OpusHeader.eitherWay(samples)
            assertEquals(n and 0xFF, n shr 8)
            assertTrue("$samples -> $n", kotlin.math.abs(n - samples) <= 128)
        }
    }

    @Test
    fun leavesAnythingElseAlone() {
        assertNull(OpusHeader.forMp4(ByteArray(0)))
        assertNull(OpusHeader.forMp4(ByteArray(40)))
        assertNull(OpusHeader.forMp4(ogg.copyOf(12)))
    }
}
