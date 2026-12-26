package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class IntegrationTest {
    @Test fun t02ControllerMatchesEveryDemoEventWithLearningOff() {
        var now = Demo.START_MS
        val saved = mutableListOf<DomainEvent>()
        val controller = SessionController(Demo.start, Clock { now }) { old, state, event ->
            assertEquals(saved.size, old)
            assertEquals(Demo.states[old + 1], state)
            saved.add(event)
        }
        Demo.script.forEach { (sec, action) ->
            now = Demo.START_MS + sec * 1000L
            val screen = controller.preview()
            assertTrue(controller.dispatch(screen.version, action).accepted)
            assertEquals(ErrorCode.STALE, controller.dispatch(screen.version, action).error)
        }
        assertEquals(Demo.steps.map { it.event }, saved)
        assertEquals(Recommendation.FINISHED, controller.preview().decision.recommendation)
    }

    @Test fun t07RecoveryRecomputesWithoutEmittingOrUsingAStaleClock() {
        val s = Demo.states[2]
        val anchor = ClockAnchor(s.lastMs, 2000, "boot")
        var reads = 0
        val engine = DecisionEngine(HistoryScope("a", "synthetic", 1)) { reads++; null }
        assertNull(engine.recover(s, anchor, s.lastMs, 2000, "other"))
        assertNull(engine.recover(s, anchor, s.lastMs + 5001, 2000, "boot"))
        assertNull(engine.recover(s, anchor, s.lastMs, 1000, "boot"))
        assertNull(engine.recover(s, anchor.copy(wallMs = s.lastMs - 1), s.lastMs, 2000, "boot"))
        assertEquals(0, reads)
        val plan = engine.recover(s, anchor, s.lastMs + 65000, 62000, "boot")!!
        assertEquals(260, plan.decision.remainingSec)
        assertEquals(Recommendation.RETURN_NOW, plan.decision.recommendation)
        assertEquals(s.version, plan.version)
    }

    @Test fun t07ExpiredRestWaitsForConfirmationAfterRestart() {
        val rest = Demo.states[6]
        val anchor = ClockAnchor(rest.lastMs, 0, "same")
        val plan = DecisionEngine().recover(rest, anchor, rest.lastMs + 60000, 60000, "same")!!
        assertEquals(Recommendation.AWAIT_CONFIRMATION, plan.decision.recommendation)
        assertEquals(10, plan.decision.remainingSec)
        assertNull(rest.outcome)
    }

    @Test fun t04NoOriginNoAdvice() {
        val s = Demo.start.copy(atOrigin = false)
        val plan = DecisionEngine().advise(s, s.startMs, Activity.WALK)
        assertEquals(Recommendation.TIMER_ONLY, plan.decision.recommendation)
        assertTrue(plan.choices.isEmpty())
        assertFalse(reduce(s, Action.StartRest(30), s.startMs).accepted)
    }

    @Test fun t09SyntheticComparisonIsReproducible() {
        val rows = javaClass.getResourceAsStream("/trips.csv")!!.bufferedReader().use { it.readLines() }
        val summary = TravelReplay.summary(TravelReplay.replay(TravelReplay.parse(rows)))
        assertEquals("ALL,,,,15,3,18.80,17.93,9,10,50,50", summary.trim().lines().last())
    }
}
