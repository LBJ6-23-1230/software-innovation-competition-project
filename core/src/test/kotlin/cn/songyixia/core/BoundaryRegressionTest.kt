package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class BoundaryRegressionTest {
    private val start = Demo.start
    private val now = start.startMs
    private val rest = reduce(start, Action.StartRest(180), now).state
    private val shorter = reduce(rest, Action.ChangeDeadline(now + 60000, "提前上课"), now + 10000).state

    @Test fun finishingAtShortenedDeadlineIsNotAnEarlyExit() {
        assertEquals(Recommendation.AWAIT_CONFIRMATION, decide(shorter, now + 60000).recommendation)
        assertEquals(Outcome.CONFIRMED, reduce(shorter, Action.End, now + 60000).state.outcome)
        assertEquals(Outcome.EXITED, reduce(shorter, Action.End, now + 59999).state.outcome)
        assertEquals(Outcome.TIMEOUT, reduce(shorter, Action.End, now + 60001).state.outcome)
    }

    @Test fun extendingBudgetCannotRestartADueRest() {
        val enlarged = reduce(shorter, Action.ChangeDeadline(now + 480000, "空档延长", true), now + 61000).state
        assertEquals(Recommendation.AWAIT_CONFIRMATION, decide(enlarged, now + 61000).recommendation)
        assertFalse(reduce(enlarged, Action.Walk, now + 61000).accepted)
    }

    @Test fun secondChoiceOffersMovementWhenItIsAvailable() {
        val engine = DecisionEngine()
        assertEquals(listOf(Activity.QUIET, Activity.WALK), engine.advise(start, now).choices.map { it.activity })
        assertEquals(listOf(Activity.LISTEN, Activity.WALK),
            engine.advise(start, now, Activity.LISTEN).choices.map { it.activity })
        assertEquals(listOf(Activity.QUIET, Activity.LISTEN),
            engine.advise(start.copy(canLeave = false), now).choices.map { it.activity })
    }
}
