package com.fearmikey.camera.domain.model

/**
 * Bookkeeping of a burst: when the next photo may be taken and when the burst is over. Photos are
 * saved while the next ones are taken, but only [maxOpen] at a time, so a slow phone takes fewer
 * photos instead of running out of memory. The next photo is asked for only when the one before has been
 * taken, so that none are left waiting when the shutter is let go. Main thread only.
 */
class BurstCapture(private val maxOpen: Int = MAX_OPEN, private val maxShots: Int = MAX_SHOTS) {
    /** Photos asked for so far. */
    var requested = 0
        private set
    var saved = 0
        private set
    var failed = 0
        private set
    private var failedInARow = 0
    private var waiting = false
    private var stopped = false

    private val open: Int get() = requested - saved - failed

    /** Counts and allows the next photo, or refuses it. */
    fun takeNext(): Boolean {
        if (stopped || requested >= maxShots || waiting || open >= maxOpen) return false
        requested++
        waiting = true
        return true
    }

    /** The photo asked for last has been exposed. */
    fun onTaken() {
        waiting = false
    }

    fun onSaved() {
        saved++
        // Not every camera reports the exposure: one that saved its photo has taken it.
        if (open == 0) waiting = false
        failedInARow = 0
    }

    /** A camera that keeps failing ends the burst. */
    fun onFailed() {
        failed++
        if (open == 0) waiting = false
        if (++failedInARow >= MAX_FAILURES) stopped = true
    }

    /** The finger is off the shutter: photos already asked for are still saved. */
    fun stop() {
        stopped = true
    }

    /** No photo is on its way and none will follow. */
    val finished: Boolean get() = open == 0 && (stopped || requested >= maxShots)

    companion object {
        const val MAX_SHOTS = 50
        const val MAX_OPEN = 3
        const val MAX_FAILURES = 3
    }
}

/**
 * What a press on the photo shutter turns into: a slide to the left starts a burst, holding still a
 * QuickTake. Distances in dp from where the finger came down, [dx] negative to the left.
 */
object ShutterSlide {
    enum class Press { UNDECIDED, BURST, HOLD }

    /** This far to the left is a slide, not a wobbling tap. */
    const val BURST_DP = 28f
    /** Already on the way to the left when the hold time is up: wait a little for the rest. */
    const val LEANING_DP = 8f
    const val LEANING_EXTRA_MS = 300L

    fun decide(dx: Float, dy: Float, heldMs: Long, holdMs: Long): Press = when {
        -dx >= BURST_DP && -dx > kotlin.math.abs(dy) -> Press.BURST
        heldMs < holdMs -> Press.UNDECIDED
        -dx >= LEANING_DP && -dx > kotlin.math.abs(dy) && heldMs < holdMs + LEANING_EXTRA_MS -> Press.UNDECIDED
        else -> Press.HOLD
    }
}
