package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

/** G1–G3 exercise the same preview, versioned tap and commit path as the clients. */
class PlannedBreakTest {
    private var now = Demo.START_MS
    private val saved = mutableListOf<DomainEvent>()

    private fun session(totalSec: Int = 600, route: RouteCosts? = Demo.start.route): SessionController {
        val plan = BreakPlan(totalSec, reserveSec = 120)
        val state = SessionState("planned", Scene.CLASS_BREAK, Demo.START_MS,
            plan.deadlineMs(Demo.START_MS), route, reserveSec = plan.reserveSec)
        return SessionController(state, Clock { now }) { _, _, event -> saved.add(event) }
    }

    private fun SessionController.tap(action: Action) {
        val result = dispatch(preview().version, action)
        assertTrue("$action failed with ${result.error}", result.accepted)
    }

    private fun SessionController.rejected(action: Action, error: ErrorCode, version: Int = state.version) {
        val before = state
        val count = saved.size
        val result = dispatch(version, action)
        assertEquals(error, result.error)
        assertNull(result.event)
        assertEquals(before, state)
        assertEquals(count, saved.size)
    }

    private fun SessionController.toCourt() {
        tap(Action.Walk)
        now += 160_000L
        tap(Action.Arrive(Point.COURT))
    }

    @Test fun g1PlanControlsBothPreviewAndTheActionThatCanActuallyStart() {
        for ((total, net) in listOf(300 to 180, 600 to 480, 900 to 780)) {
            val controller = session(total)
            val preview = controller.preview(Activity.WALK)
            assertEquals(net, preview.decision.remainingSec)
            assertEquals(total != 300, preview.decision.canWalk)
            if (total == 300) {
                assertFalse(preview.choices.any { it.activity == Activity.WALK })
                controller.rejected(Action.Walk, ErrorCode.INVALID_ACTION)
                controller.tap(Action.StartRest(90))
            } else {
                controller.tap(Action.Walk)
                assertEquals(net, saved.last().payload["budgetSec"])
                assertEquals(120, saved.last().payload["reserveSec"])
            }
        }
    }

    @Test fun g2WaitingIsChargedOnceAndBothCostTiesRequireReturning() {
        val controller = session()
        controller.toCourt()
        val cases = listOf(
            Triple(0, 320, Recommendation.CAN_CONTINUE),
            Triple(20, 300, Recommendation.RETURN_NOW),
            Triple(60, 260, Recommendation.RETURN_NOW),
            Triple(130, 190, Recommendation.RETURN_NOW),
            Triple(140, 180, Recommendation.INSUFFICIENT)
        )
        for ((wait, remaining, expected) in cases) {
            now = Demo.START_MS + (160 + wait) * 1000L
            if (wait > 0) controller.tap(Action.WaitHere)
            val decision = controller.preview().decision
            assertEquals(remaining, decision.remainingSec)
            assertEquals(expected, decision.recommendation)
            assertEquals(expected == Recommendation.CAN_CONTINUE, saved.last().payload["canContinue"])
            if (wait > 0) controller.rejected(Action.Continue, ErrorCode.INVALID_ACTION)
        }
        assertEquals(listOf(20L, 40L, 70L, 10L), saved.drop(2).map { it.payload["waitSec"] })
    }

    @Test fun g2TimeCanInvalidateAnUnchangedScreenVersion() {
        val controller = session()
        controller.toCourt()
        val drawn = controller.preview()
        assertEquals(Recommendation.CAN_CONTINUE, drawn.decision.recommendation)
        now += 20_000L
        controller.rejected(Action.Continue, ErrorCode.INVALID_ACTION, drawn.version)
        assertEquals(Recommendation.RETURN_NOW, controller.preview().decision.recommendation)
    }

    @Test fun g2RouteExpiryAtTapTimeHidesCostsWithoutPreventingManualReturn() {
        val controller = session(route = Demo.start.route!!.copy(validUntilMs = now + 160_001L))
        controller.toCourt()
        val drawn = controller.preview()
        assertEquals(Recommendation.CAN_CONTINUE, drawn.decision.recommendation)
        now++
        controller.rejected(Action.Continue, ErrorCode.INVALID_ACTION, drawn.version)
        val expired = controller.preview().decision
        assertEquals(Recommendation.TIMER_ONLY, expired.recommendation)
        assertEquals("EXPIRED", expired.reason)
        assertNull(expired.returnSec)
        assertNull(expired.continueSec)
        controller.tap(Action.Return)
        assertEquals(Recommendation.TIMER_ONLY, controller.preview().decision.recommendation)
    }

    @Test fun g2LostPositionInvalidatesOldButtonsAndNeverReenablesWalkingAdvice() {
        val controller = session()
        controller.toCourt()
        val old = controller.preview()
        controller.tap(Action.Lost)
        controller.rejected(Action.Continue, ErrorCode.STALE, old.version)
        controller.rejected(Action.Continue, ErrorCode.INVALID_ACTION)
        val lost = controller.preview().decision
        assertEquals(Recommendation.TIMER_ONLY, lost.recommendation)
        assertNull(lost.continueSec)
        assertNull(lost.returnSec)
        controller.tap(Action.Return)
        assertEquals(Recommendation.TIMER_ONLY, controller.preview().decision.recommendation)
        controller.rejected(Action.StartRest(20), ErrorCode.INVALID_ACTION)
    }

    @Test fun g3RestRequiresConfirmedHomeAndTenSecondsToSpare() {
        for ((remaining, expected) in listOf(29 to null, 30 to 20, 69 to 20, 70 to 60, 100 to 90, 190 to 180)) {
            now = Demo.START_MS
            val controller = session()
            controller.tap(Action.Walk)
            controller.rejected(Action.StartRest(20), ErrorCode.INVALID_ACTION)
            now += 100_000L
            controller.tap(Action.Arrive(Point.COURT))
            controller.rejected(Action.StartRest(20), ErrorCode.INVALID_ACTION)
            controller.tap(Action.Return)
            now = Demo.START_MS + (480 - remaining) * 1000L
            controller.rejected(Action.StartRest(20), ErrorCode.INVALID_ACTION)
            controller.tap(Action.Home)
            val advice = controller.preview()
            assertEquals(remaining, advice.decision.remainingSec)
            assertEquals(expected, advice.decision.restSec)
            if (expected == null) {
                assertTrue(advice.endFirst)
                controller.rejected(Action.StartRest(20), ErrorCode.NO_BUDGET)
            } else {
                controller.tap(Action.StartRest(expected))
                assertEquals(now + expected * 1000L, controller.state.restUntilMs)
            }
        }
    }

    @Test fun g3DoubleTapAndDeadlineChangesCannotReviveAnOldRestOffer() {
        val controller = session()
        controller.toCourt()
        controller.tap(Action.Return)
        now += 250_000L
        val returning = controller.preview()
        controller.tap(Action.Home)
        controller.rejected(Action.Home, ErrorCode.STALE, returning.version)
        val home = controller.preview()
        assertEquals(60, home.decision.restSec)
        controller.tap(Action.ChangeDeadline(now + 30_000L, "提前上课"))
        controller.rejected(Action.StartRest(60), ErrorCode.STALE, home.version)
        assertEquals(20, controller.preview().decision.restSec)
        now++
        controller.rejected(Action.StartRest(20), ErrorCode.NO_BUDGET)
        now = controller.state.deadlineMs
        assertEquals(0, controller.preview().decision.remainingSec)
        assertEquals(Recommendation.END_ONLY, controller.preview().decision.recommendation)
        assertEquals(5, saved.size)
    }
}
