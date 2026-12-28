package com.fearmikey.camera.domain.model

/**
 * Whether the capture session of the latest bind is open and delivers frames.
 *
 * Binding again before that was dangerous with CameraX 1.5.3 (1.7 has a new camera engine; the guard
 * stays until phones have shown it is not needed): it closes the surfaces of the use cases
 * it replaces at once, and a session still being opened with them fails. CameraX then keeps the
 * failed session, and every later attach or detach throws on it, so the camera is dead until all use
 * cases are unbound (Camera2CameraImpl.tryDetachUseCases: updateCaptureSessionConfig before
 * resetCaptureSession). A fixed wait can't rule that out: CameraX itself may wait 1.5 s for earlier
 * requests before it opens a session. So a bind that comes earlier unbinds everything
 * first, and the app stabilizer's own binds wait.
 *
 * CameraX 1.7 reports a session being configured or closed with a placeholder instead of the session,
 * and possibly for the session before as well. Only frames carry the real one, so they tell which
 * session is running; the reports only say that something opened or closed.
 *
 * [bind] and [unsettle] on the main thread, the rest on the camera's.
 */
class SessionGate {
    private var bind = 0
    /** The bind's session was configured. */
    private var open = false
    /** The session of the last frame, and the one that ran when the bind started. */
    private var latest: Any? = null
    private var before: Any? = null
    private var frames = 0

    /** Open, with [FRAMES] frames delivered. */
    @get:Synchronized
    var ready = false
        private set

    /** A new bind: nothing is known about its session. Returns its number for [configured]. */
    @Synchronized
    fun bind(): Int {
        open = false
        before = latest
        unsettle()
        return ++bind
    }

    /** Camera2 configured a session for the use cases of bind number [of]. */
    @Synchronized
    fun configured(of: Int) {
        if (of != bind) return
        open = true
        unsettle()
    }

    /** [session] delivered a frame. True when that makes the gate [ready]. */
    @Synchronized
    fun frame(session: Any): Boolean {
        if (session !== latest) {
            latest = session
            unsettle()
        }
        if (ready || !open || session === before || ++frames < FRAMES) return false
        ready = true
        return true
    }

    /**
     * A session was closed, maybe the one before (its report can come late): count anew. If it was the
     * running one, no frames come until CameraX opens another (after a recording, or on returning to the app).
     */
    @Synchronized
    fun closed() = unsettle()

    /** CameraX may be about to open another session by itself (a recording ended): count anew. */
    @Synchronized
    fun unsettle() {
        frames = 0
        ready = false
    }

    companion object {
        const val FRAMES = 5
    }
}
