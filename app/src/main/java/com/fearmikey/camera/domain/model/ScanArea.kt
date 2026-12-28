package com.fearmikey.camera.domain.model

/**
 * The middle of an upright analysis frame ([frameWidth] x [frameHeight]), where people hold a code. Enlarged by
 * [ENLARGE] it gives the decoder what small and slightly blurred codes lack. Unit-tested.
 */
class ScanArea(val left: Int, val top: Int, val width: Int, val height: Int, private val frameWidth: Int, private val frameHeight: Int) {

    /** x/y pairs normalized to this area, normalized to the frame instead. */
    fun toFrame(corners: List<Float>): List<Float> = corners.mapIndexed { i, v ->
        if (i % 2 == 0) (left + v * width) / frameWidth else (top + v * height) / frameHeight
    }

    companion object {
        const val ENLARGE = 1.5f
        private const val SHARE = 0.7f

        fun middle(frameWidth: Int, frameHeight: Int): ScanArea {
            val width = (frameWidth * SHARE).toInt().coerceAtLeast(1)
            // Not the whole height of a tall frame: that would only take longer.
            val height = minOf((width * 1.2f).toInt(), frameHeight).coerceAtLeast(1)
            return ScanArea((frameWidth - width) / 2, (frameHeight - height) / 2, width, height, frameWidth, frameHeight)
        }
    }
}
