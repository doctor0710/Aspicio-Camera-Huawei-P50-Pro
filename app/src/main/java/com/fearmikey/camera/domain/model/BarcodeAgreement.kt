package com.fearmikey.camera.domain.model

/**
 * Live scanning only believes a product barcode once two frames gave the same number. A single read is weak
 * evidence: the only check is one digit, so one in ten random numbers passes, and the grain of a leather
 * steering wheel was read as 187188111121. Numbers of 8 digits need a third read: part of a longer barcode is
 * sometimes taken for one, the same way in several frames. QR codes correct their own errors and count at once.
 * One thread. Unit-tested.
 */
class BarcodeAgreement {
    private class Read(var times: Int, var lastMs: Long)

    private val reads = HashMap<String, Read>()

    /** The [found] codes of the frame at [nowMs] that can be believed. */
    fun filter(found: List<ScannedCode>, nowMs: Long): List<ScannedCode> {
        reads.values.removeIf { nowMs - it.lastMs > WITHIN_MS }
        return found.filter { code ->
            if (code.format == CodeFormat.QR_CODE) return@filter true
            val read = reads.getOrPut(code.text) { Read(0, nowMs) }
            read.times++
            read.lastMs = nowMs
            read.times >= if (code.text.length <= SHORT) NEEDED_SHORT else NEEDED
        }
    }

    companion object {
        const val NEEDED = 2
        const val NEEDED_SHORT = 3
        private const val SHORT = 8
        /** A real barcode is missed now and then, more often than not when it is small or the hand shakes. */
        const val WITHIN_MS = 2000L
    }
}
