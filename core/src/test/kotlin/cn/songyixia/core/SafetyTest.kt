package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class SafetyTest {
    private val court = Demo.states[2]
    private val now = court.lastMs

    @Test fun waitIsIncrementalAndSurvivesAnEdit() {
        val edited = reduce(court, Action.ChangeDeadline(court.deadlineMs - 10000, "提前"), now + 15000)
        val first = reduce(edited.state, Action.WaitHere, now + 60000)
        val second = reduce(first.state, Action.WaitHere, now + 70000)
        assertEquals(60L, first.event!!.payload["waitSec"])
        assertEquals(10L, second.event!!.payload["waitSec"])
    }

    @Test fun returnDoesNotRestoreAnUnknownPosition() {
        val lost = reduce(court, Action.Lost, now).state
        val returning = reduce(lost, Action.Return, now).state
        assertEquals(Recommendation.TIMER_ONLY, decide(returning, now).recommendation)
        assertFalse(reduce(returning, Action.StartRest(20), now).accepted)
        assertTrue(reduce(returning, Action.Home, now).accepted)
    }

    @Test fun equalityWithReturnCostWinsEvenIfNextPathIsFaster() {
        val costs = RouteCosts(160, 320, 50, 250)
        assertEquals(Recommendation.RETURN_NOW, decide(court, now, costs).recommendation)
    }

    @Test fun noWalkFromExpiredRestOrSecondLapAfterHome() {
        val start = Demo.start
        val rest = reduce(start, Action.StartRest(20), start.startMs).state
        val due = start.startMs + 20000
        assertEquals(Recommendation.AWAIT_CONFIRMATION, decide(rest, due).recommendation)
        assertFalse(reduce(rest, Action.Walk, due).accepted)
        val home = reduce(court, Action.Home, now).state.copy(deadlineMs = now + 600000)
        assertFalse(reduce(home, Action.Walk, now).accepted)
        val extra = reduce(home, Action.StartRest(60), now).state
        assertFalse(reduce(extra, Action.Walk, now).accepted)
    }

    @Test fun extremeTimesNeverWrap() {
        assertEquals(0, BudgetPolicy.left(Long.MIN_VALUE, 1))
        assertEquals(Int.MAX_VALUE, BudgetPolicy.left(Long.MAX_VALUE, -1))
        assertNull(ClockAnchor(Long.MAX_VALUE, 0, "a").restore(Long.MIN_VALUE, 1, "a"))
    }
}
