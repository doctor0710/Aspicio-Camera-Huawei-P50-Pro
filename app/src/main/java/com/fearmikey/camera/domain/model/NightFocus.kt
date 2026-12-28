package com.fearmikey.camera.domain.model

import kotlin.math.abs

/**
 * Where the lens stays during a Night burst. The camera is opened anew for it, and focusing again would
 * be time the phone has to be held still: the viewfinder has already focused on the same view
 * ([fromViewfinder]). Only when it hasn't does the new session look for focus itself, and in the dark
 * that may not find anything before metering is over ([choose]).
 */
object NightFocus {

    enum class State { FOCUSED, SEARCHING, FAILED, UNKNOWN }

    /** A lens position ([distance] in diopters) with autofocus' own verdict on it. */
    data class Reading(val distance: Float?, val state: State, val lens: String?, val zoom: Float)

    data class Choice(val distance: Float?, val fromViewfinder: Boolean)

    /** How the lens is kept in place during the burst. */
    enum class Hold {
        /** Sent to a position in diopters. On many lenses that is only roughly the position that was read. */
        DISTANCE,

        /** Continuous autofocus is locked where it is (AF trigger, at once when it is in focus). */
        LOCK,

        /** Autofocus after a tap is locked already. */
        LOCKED,
    }

    /**
     * After metering in the burst's own session ([metered]: how that ended) the lens stays where autofocus put it: it may
     * still have been moving when its position was read, and a position isn't exact.
     * Only without focus, or with one from elsewhere ([lockedByUser]: a long press), it is sent to a distance.
     */
    fun hold(metered: Reading?, choice: Choice, tapped: Boolean, lockedByUser: Boolean): Hold = when {
        metered?.state != State.FOCUSED || choice.fromViewfinder || lockedByUser -> Hold.DISTANCE
        tapped -> Hold.LOCKED
        else -> Hold.LOCK
    }

    /**
     * Lens position to shoot with right away, null when the viewfinder has none to offer. [now]: its
     * newest frame, [last]: the last time it was in focus. After a tap ([tapped]) only the focus on the
     * tapped spot counts. [zoom]: the burst's.
     */
    fun fromViewfinder(now: Reading?, last: Reading?, tapped: Boolean, zoom: Float): Float? {
        fun Reading.fits() = state == State.FOCUSED && distance != null && abs(this.zoom - zoom) < 0.02f * zoom
        if (now == null) return null
        if (now.fits()) return now.distance
        return if (!tapped && last != null && last.fits() && last.lens == now.lens) last.distance else null
    }

    /** Closer than this (diopters: 1 m) the viewfinder's focus needs the burst's own search to agree. */
    private const val NEAR = 1f

    /**
     * [metered]: when metering for the burst ended. [viewfinder]: where the viewfinder was in focus a moment
     * ago ([FocusMemory]). Positions of different lenses can't be compared.
     * A search that failed and a viewfinder that claims something near don't go together: in a dark room the lens
     * was sent to 40 cm that way, and the whole photo was blurred. The camera's own position is better then.
     * [resting]: the lens's hyperfocal distance, sharp from a few meters to infinity on a main camera; better than
     * wherever an unfinished search happens to be. Null when unknown.
     */
    fun choose(metered: Reading, viewfinder: Reading?, resting: Float? = null): Choice {
        val usable = viewfinder != null && viewfinder.state == State.FOCUSED && viewfinder.distance != null &&
            abs(viewfinder.zoom - metered.zoom) < 0.02f * metered.zoom && viewfinder.lens == metered.lens
        val missed = metered.state == State.SEARCHING || metered.state == State.FAILED
        return when {
            !missed -> Choice(metered.distance, false)
            usable && (metered.state == State.SEARCHING || viewfinder!!.distance!! <= NEAR) -> Choice(viewfinder!!.distance, true)
            metered.state == State.SEARCHING && metered.distance != null && resting != null -> Choice(resting, false)
            else -> Choice(metered.distance, false)
        }
    }
}

/**
 * Where the viewfinder was in focus last, for as long as that says something about what it shows now: the phone
 * may have been pointed elsewhere since. Written on the camera thread, read on others. Unit-tested.
 */
class FocusMemory {
    private var focus: NightFocus.Reading? = null
    private var focusNs = 0L
    private var newestNs = 0L

    /** A viewfinder frame taken at [timeNs]. */
    @Synchronized
    fun update(reading: NightFocus.Reading, timeNs: Long) {
        newestNs = timeNs
        if (reading.state == NightFocus.State.FOCUSED) {
            focus = reading
            focusNs = timeNs
        }
    }

    /** Null when the newest frame is more than [MAX_AGE_NS] later than the focus. */
    @Synchronized
    fun recent(): NightFocus.Reading? = focus?.takeIf { newestNs - focusNs in 0..MAX_AGE_NS }

    @Synchronized
    fun clear() {
        focus = null
    }

    companion object {
        const val MAX_AGE_NS = 1_000_000_000L
    }
}
