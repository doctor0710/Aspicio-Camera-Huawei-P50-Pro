package com.fearmikey.camera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionGateTest {
    private val gate = SessionGate()
    private val photo = Any()
    private val video = Any()

    /** How many of [count] frames opened the gate. */
    private fun frames(session: Any, count: Int = SessionGate.FRAMES) = (1..count).count { gate.frame(session) }

    @Test fun `ready once its session is configured and delivers frames`() {
        val n = gate.bind()
        assertEquals("not configured yet", 0, frames(photo, 50))
        gate.configured(n)
        assertFalse("configured alone is not enough", gate.ready)
        assertFalse(gate.frame(photo))
        assertEquals("told exactly once", 1, frames(photo, 20))
        assertTrue(gate.ready)
    }

    @Test fun `frames of the session before don't count`() {
        gate.configured(gate.bind())
        frames(photo)
        val n = gate.bind()
        assertFalse(gate.ready)
        assertEquals("the old session runs on until the new one opens", 0, frames(photo, 50))
        gate.configured(n)
        assertEquals("its last frames can still arrive", 0, frames(photo, 50))
        assertEquals(1, frames(video))
    }

    @Test fun `a late answer for an earlier bind is ignored`() {
        val first = gate.bind()
        gate.bind()
        gate.configured(first)
        assertEquals(0, frames(photo, 50))
        assertFalse(gate.ready)
    }

    @Test fun `a session that never opens is never ready`() {
        gate.bind()
        assertEquals(0, frames(photo, 100))
        assertFalse(gate.ready)
    }

    @Test fun `CameraX opening another session by itself starts the count again`() {
        val n = gate.bind()
        gate.configured(n)
        gate.configured(n) // both use cases report it
        frames(photo)
        assertTrue(gate.ready)
        gate.configured(n)
        assertFalse(gate.ready)
        assertEquals(1, frames(video))
        gate.unsettle()
        assertFalse(gate.ready)
        assertEquals(1, frames(video))
    }

    @Test fun `a second report after the first frame doesn't block the session`() {
        val n = gate.bind()
        gate.configured(n)
        gate.frame(photo)
        gate.configured(n)
        assertEquals(1, frames(photo))
    }

    @Test fun `frames of another session start the count again`() {
        gate.configured(gate.bind())
        frames(photo)
        assertFalse(gate.frame(video))
        assertFalse("not reported, but it is a new session", gate.ready)
        assertEquals(1, frames(video))
    }

    @Test fun `the session before closing late only delays`() {
        gate.configured(gate.bind())
        frames(photo)
        gate.configured(gate.bind())
        frames(video)
        assertTrue(gate.ready)
        gate.closed()
        assertFalse("which one closed is not known", gate.ready)
        assertEquals("the running one goes on", 1, frames(video))
    }

    @Test fun `a closed session is not ready until another one runs`() {
        val n = gate.bind()
        gate.configured(n)
        frames(video)
        gate.closed()
        assertFalse(gate.ready)
        gate.configured(n)
        assertFalse(gate.ready)
        assertEquals(1, frames(photo))
    }
}
