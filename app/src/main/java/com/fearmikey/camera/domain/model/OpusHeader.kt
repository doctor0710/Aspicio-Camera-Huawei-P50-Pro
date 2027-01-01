package com.fearmikey.camera.domain.model

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The Opus header an MP4 file needs (its dOps box), free of Android types (OpusHeaderTest).
 *
 * MediaCodec describes an Opus track with Ogg's header (RFC 7845, "OpusHead"), sometimes wrapped in
 * Android's own "AOPUSHDR" block. MP4's has the same fields, but as version 0 and with the high byte
 * first. Media3 1.9.0 copies the bytes after the first eight as they are, and players such as
 * ffmpeg's then refuse the whole file.
 *
 * Players built on Media3 (up to 1.11.1 at least, for example in Signal) read the pre-skip with the
 * low byte first, against the MP4 rules: the usual 312 samples became 14337, so they dropped the
 * first 0.3 s of sound. [eitherWay] writes a pre-skip that both readings agree on.
 */
object OpusHeader {
    private val MAGIC = "OpusHead".toByteArray(Charsets.US_ASCII)
    private const val FIXED_SIZE = 11

    /** [codecData] (csd-0) as eight bytes for Media3 to skip and the content of the dOps box; null when it holds no Opus header. */
    fun forMp4(codecData: ByteArray): ByteArray? {
        val start = (0..codecData.size - MAGIC.size).firstOrNull { i -> MAGIC.indices.all { codecData[i + it] == MAGIC[it] } } ?: return null
        val header = ByteBuffer.wrap(codecData).order(ByteOrder.LITTLE_ENDIAN)
        header.position(start + MAGIC.size)
        if (header.remaining() < FIXED_SIZE) return null
        header.get() // Ogg's version, 1
        val channels = header.get()
        val preSkip = header.short
        val sampleRate = header.int
        val gain = header.short
        val mappingFamily = header.get()
        // Family 0 (mono and stereo) has no channel table; the others: two counts and one byte per channel.
        val table = if (mappingFamily.toInt() == 0) 0 else 2 + channels
        if (header.remaining() < table) return null
        return ByteBuffer.allocate(MAGIC.size + FIXED_SIZE + table).apply { // big-endian
            put(MAGIC)
            put(0) // dOps version
            put(channels)
            putShort(eitherWay(preSkip.toInt() and 0xFFFF).toShort())
            putInt(sampleRate)
            putShort(gain)
            put(mappingFamily)
            repeat(table) { put(header.get()) }
        }.array()
    }

    /** The closest number of samples whose two bytes are equal: 257 for 312, which is 1 ms less. */
    internal fun eitherWay(preSkip: Int): Int = ((preSkip + 128) / 257).coerceAtMost(255) * 257
}
