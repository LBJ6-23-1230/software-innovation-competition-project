package cn.songyixia.core

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class DecisionTest {
    private val expected = JsonParser.parseReader(
        checkNotNull(javaClass.getResourceAsStream("/expected.json")).reader()
    ).asJsonObject
    private val route = RouteCosts(160, 190, 50, 250)
    private val origin = Demo.start
    private val court = Demo.states[2]
    private val waiting = Demo.states[3]

    private fun checkPoint(set: String, index: Int, state: SessionState, costs: RouteCosts = route) {
        val row = expected.getAsJsonArray(set)[index].asJsonArray
        val decision = decide(state, state.lastMs, costs)
        assertEquals(row[0].asInt, decision.remainingSec)
        assertEquals(row[1].asInt, decision.continueSec)
        assertEquals(row[2].asInt, decision.returnSec)
        assertEquals(row[3].asString, decision.recommendation.name)
    }

    @Test fun t01CostChangesWithoutMoving() {
        checkPoint("T01", 0, court)
        checkPoint("T01", 1, court, route.copy(returnSec = 270, farReturnSec = 330))
    }

    @Test fun t02SameDeadlineThroughRest() {
        assertEquals(expected.getAsJsonObject("T02").getAsJsonArray("remainingSec").map { it.asInt },
            Demo.states.drop(1).map { decide(it, it.lastMs, route).remainingSec })
        assertEquals(1, Demo.states.map { it.deadlineMs }.distinct().size)
        val spec = expected.getAsJsonObject("T02")
        val afterWait = decide(waiting, waiting.lastMs)
        assertEquals(spec["afterWait"].asJsonArray.map { it.asString }, listOf(
            afterWait.remainingSec, afterWait.continueSec, afterWait.returnSec,
            afterWait.recommendation.name).map { it.toString() })
        val home = Demo.states[5]
        assertEquals(spec["restSec"].asInt, decide(home, home.lastMs).restSec)
        assertEquals(spec["sessions"].asInt, Demo.states.map { it.sessionId }.distinct().size)
        assertEquals(spec["segments"].asInt, Demo.states.last().segments.size)
        assertEquals(Outcome.CONFIRMED, Demo.states.last().outcome)
    }

    @Test fun t03EarlierDeadlineAndStaleButtons() {
        listOf(court, waiting).forEachIndexed { index, s ->
            val updated = reduce(s, Action.ChangeDeadline(s.deadlineMs - 120000, "课前准备"), s.lastMs).state
            checkPoint("T03", index, updated)
            assertEquals(s.deadlineMs, updated.originalDeadlineMs)
            assertEquals(ErrorCode.STALE, reduce(updated, Action.Return, s.lastMs, s.version).error)
            assertEquals(ErrorCode.NEED_CONFIRMATION,
                reduce(updated, Action.ChangeDeadline(s.deadlineMs, "恢复"), s.lastMs).error)
        }
    }

    @Test fun t04UnknownNeverStartsRestOutside() {
        val unknown = reduce(court, Action.Lost, court.lastMs).state
        assertEquals(Recommendation.TIMER_ONLY, decide(unknown, unknown.lastMs).recommendation)
        assertNull(decide(unknown, unknown.lastMs).returnSec)
        assertFalse(reduce(unknown, Action.StartRest(60), unknown.lastMs).accepted)
        assertTrue(reduce(unknown, Action.Home, unknown.lastMs).accepted)
    }

    @Test fun t04HardFiltersTakePriority() {
        for (s in listOf(origin.copy(scene = Scene.BEDTIME), origin.copy(canLeave = false),
            origin.copy(routeOpen = false), origin.copy(atOrigin = false), origin.copy(route = null))) {
            assertFalse(decide(s, s.startMs).canWalk)
            assertFalse(reduce(s, Action.Walk, s.startMs).accepted)
        }
        assertFalse(origin.copy(scene = Scene.BEDTIME, reminders = true).mayNotify)
        assertFalse(origin.copy(quiet = true, reminders = true).mayNotify)
    }

    @Test fun t05RefusalSurvivesGoalChanges() {
        val s = reduce(origin, Action.DeclineWalk, origin.startMs).state
        assertFalse(reduce(s, Action.Walk, s.lastMs).accepted)
        assertFalse(PreferenceRanker.rank(s, s.lastMs, emptyList(), Activity.WALK).any { it.activity == Activity.WALK })
    }

    @Test fun t07RecoverUsesMonotonicTimeOrRequiresReview() {
        val anchor = ClockAnchor(100000, 3000, "boot1")
        assertEquals(102000L, anchor.restore(102000, 5000, "boot1"))
        assertNull(anchor.restore(102000, 5000, "boot2"))
        assertNull(anchor.restore(999999, 5000, "boot1"))
    }

    @Test fun t08StrictBoundaries() {
        fun at(b: Int) = decide(court, court.deadlineMs - b * 1000L).recommendation
        assertEquals(Recommendation.RETURN_NOW, at(300))
        assertEquals(Recommendation.RETURN_NOW, at(190))
        assertEquals(Recommendation.INSUFFICIENT, at(189))
        val rows = expected.getAsJsonObject("T08")
        rows.getAsJsonArray("remainingSec").forEachIndexed { i, v ->
            val sec = rows.getAsJsonArray("restSec")[i]
            assertEquals(if (sec.isJsonNull) null else sec.asInt, RestPolicy.offer(v.asInt))
        }
    }

    @Test fun t08RecheckAtClick() {
        val s = Demo.states[5]
        assertFalse(reduce(s, Action.StartRest(60), s.lastMs + 1).accepted)
        assertTrue(reduce(s, Action.StartRest(20), s.lastMs + 1000).accepted)
        assertFalse(reduce(s, Action.Home, s.lastMs).accepted)
    }

    @Test fun timeIsNeverResetOrNegative() {
        assertEquals(480, BudgetPolicy.left(origin.deadlineMs, origin.startMs))
        assertEquals(0, BudgetPolicy.left(origin.deadlineMs, origin.deadlineMs + 1000))
        assertEquals(180, BudgetPolicy.left(BudgetPolicy.net(0, 180), 0))
        val late = reduce(Demo.states[4], Action.Home, origin.deadlineMs + 1000).state
        assertNull(decide(late, late.lastMs).restSec)
        assertEquals(Outcome.TIMEOUT, reduce(late, Action.End, late.lastMs).state.outcome)
    }
}
