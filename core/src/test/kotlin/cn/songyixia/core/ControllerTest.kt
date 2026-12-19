package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class ControllerTest {
    @Test fun failedWriteCanRetryAndOldTapCannotCommit() {
        var committed = 0
        var unavailable = true
        val controller = SessionController(Demo.start, Clock { Demo.START_MS }) { version, s, e ->
            check(!unavailable)
            assertEquals(version + 1, s.version)
            assertEquals(s.version, e.seq)
            committed++
        }
        assertTrue(runCatching { controller.dispatch(0, Action.Walk) }.isFailure)
        assertEquals(Demo.start, controller.state)
        unavailable = false
        assertTrue(controller.dispatch(0, Action.Walk).accepted)
        assertEquals(ErrorCode.STALE, controller.dispatch(0, Action.Return).error)
        assertEquals(1, committed)
    }
    @Test fun expiredRouteStopsPredictions() {
        val s = Demo.states[2]
        val expired = s.copy(route = s.route!!.copy(validUntilMs = s.lastMs))
        assertNull(decide(expired, s.lastMs).returnSec)
        assertFalse(reduce(expired, Action.Continue, s.lastMs).accepted)
    }
    @Test fun farPointAllowsReturnOnly() {
        val s = Demo.states[2]
        val walking = reduce(s, Action.Continue, s.lastMs).state
        val far = reduce(walking, Action.Arrive(Point.SHADE), s.lastMs + 50000).state
        assertEquals(250, decide(far, far.lastMs).returnSec)
        assertFalse(reduce(far, Action.Continue, far.lastMs).accepted)
    }
    @Test fun extensionPreservesOriginal() {
        val s = Demo.states[2]
        val edited = reduce(s, Action.ChangeDeadline(s.deadlineMs + 60000, "测试", true), s.lastMs).state
        assertEquals(s.deadlineMs + 60000, edited.deadlineMs)
        assertEquals(s.originalDeadlineMs, edited.originalDeadlineMs)
        assertEquals(ErrorCode.CLOCK_REVERSED, reduce(s, Action.Return, s.lastMs - 1).error)
    }
}
