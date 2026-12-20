package cn.songyixia.core

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    private val scope = HistoryScope("demo-a", "synthetic", 2)
    private val start = Demo.start
    private val court = Demo.states[2]
    private val back = Leg("demo-v1", "court", "study")
    private val far = back.copy(from = "shade")
    private val answer = Feedback("x", start.scene, Activity.LISTEN, 1, true, true)
    private val records = listOf(180, 190, 200, 210, 240).mapIndexed { i, v ->
        Observation(back, i.toLong(), v + 60, 60)
    }
    private val sample = HistorySnapshot(scope, start.deadlineMs, records,
        listOf(answer, answer.copy(targetId = "y", willing = false)), learning = true)
    private var cache: HistorySnapshot? = sample
    private val engine = DecisionEngine(scope) { cache }

    @Test fun t09BothNumbersComeFromTheContract() {
        val expected = javaClass.getResourceAsStream("/expected.json")!!.reader().use {
            JsonParser.parseReader(it).asJsonObject.getAsJsonObject("T09")
        }
        val plan = engine.advise(court, court.lastMs)
        assertEquals(expected["travelSec"].asInt, plan.decision.returnSec)
        assertEquals(Estimate(200, 5, 210), plan.estimates[back])
        assertEquals(250, plan.estimates[far]!!.seconds)
        val choice = engine.advise(start, start.startMs).choices.first()
        assertEquals(Activity.LISTEN, choice.activity)
        assertEquals("HISTORY", choice.reason)
        assertEquals(expected["preference"].asDouble, choice.score, 1e-9)
        cache = null
        assertEquals(Activity.QUIET, engine.advise(start, start.startMs).choices.first().activity)
    }

    @Test fun t09ScopeExpiryAndOptOutRestoreFixedValues() {
        for ((bad, mode) in listOf(
            sample.copy(scope = scope.copy(owner = "demo-b")) to HistoryMode.SCOPE_MISMATCH,
            sample.copy(scope = scope.copy(dataset = "other")) to HistoryMode.SCOPE_MISMATCH,
            sample.copy(scope = scope.copy(consentRev = 1)) to HistoryMode.SCOPE_MISMATCH,
            sample.copy(validUntilMs = start.startMs) to HistoryMode.EXPIRED,
            sample.copy(learning = false, transfer = true) to HistoryMode.OFF,
            null to HistoryMode.OFF
        )) {
            cache = bad
            val plan = engine.advise(court, court.lastMs)
            assertEquals(mode, plan.historyMode)
            assertTrue(plan.estimates.isEmpty())
            assertEquals(190, plan.decision.returnSec)
            assertTrue(engine.advise(start, start.startMs).choices.all { it.score == 0.5 })
        }
    }

    @Test fun t01ArrivalEventAndClickUseTheSamePersonalizedPolicy() {
        cache = sample.copy(observations = records.map { it.copy(leg = far, totalSec = 470) })
        val out = Demo.states[1]
        val committed = mutableListOf<DomainEvent>()
        val controller = SessionController(out, Clock { court.lastMs }, engine) { _, _, e -> committed.add(e) }
        controller.dispatch(out.version, Action.Arrive(Point.COURT))
        assertEquals(false, committed.single().payload["canContinue"])
        val plan = controller.preview()
        assertEquals(380, plan.decision.continueSec)
        assertEquals(Recommendation.RETURN_NOW, plan.decision.recommendation)
        assertFalse(controller.dispatch(plan.version, Action.Continue).accepted)
        assertEquals(1, committed.size)
        assertEquals(start.route, controller.state.route)
        assertEquals(plan, controller.preview())
    }

    @Test fun t08RevocationBetweenRenderAndTapCannotReuseOldCosts() {
        val s = start.copy(deadlineMs = start.startMs + 330000)
        cache = sample.copy(observations = records.map { it.copy(totalSec = 160) })
        val controller = SessionController(s, Clock { s.startMs }, engine) { _, _, _ -> fail() }
        val drawn = controller.preview(Activity.WALK)
        assertTrue(drawn.decision.canWalk)
        cache = null
        assertFalse(controller.dispatch(drawn.version, Action.Walk).accepted)
        assertEquals("ROUND_TRIP_TOO_LONG", controller.preview().decision.reason)
    }

    @Test fun t04HardFilterBeatsWishAndHidesExpiredEstimates() {
        val expired = start.copy(route = start.route!!.copy(validUntilMs = start.startMs))
        val refused = reduce(start, Action.DeclineWalk, start.startMs).state
        for (s in listOf(expired, refused, start.copy(origin = "other"), start.copy(scene = Scene.BEDTIME))) {
            val plan = engine.advise(s, s.startMs, Activity.WALK)
            assertTrue(plan.estimates.isEmpty())
            assertFalse(plan.choices.any { it.activity == Activity.WALK })
            assertFalse(engine.apply(s, Action.Walk, s.startMs, 0).accepted)
        }
        assertTrue(engine.advise(court.copy(point = null), court.lastMs).estimates.isEmpty())
    }

    @Test fun t05CombinationOnlyChangesHomeOrderAndCanBeErased() {
        val home = Demo.states[5]
        val negative = answer.copy(activity = Activity.WALK_THEN_REST, relaxed = false, willing = false)
        cache = sample.copy(feedback = listOf(negative))
        assertTrue(engine.advise(home, home.lastMs).endFirst)
        assertFalse(engine.advise(home, home.lastMs, Activity.WALK_THEN_REST).endFirst)
        assertTrue(engine.advise(start, start.startMs).choices.all { it.score == 0.5 })
        cache = sample.copy(feedback = listOf(negative.copy(deleted = true, rev = 2), negative))
        assertFalse(engine.advise(home, home.lastMs).endFirst)
    }

    @Test fun t05ConflictHasNoVoteAndDuplicatesCountOnlyOnce() {
        fun score(vararg data: Feedback) =
            PreferenceRanker.score(start.scene, Activity.LISTEN, 5, data.toList())
        assertEquals(score(answer), score(answer, answer), 0.0)
        val conflict = answer.copy(relaxed = false)
        assertEquals(0.5, score(answer, conflict), 0.0)
        assertEquals(0.5, score(conflict, answer), 0.0)
        assertEquals(score(answer), score(answer, conflict, answer.copy(rev = 2)), 0.0)
    }

    @Test fun t09BadSecondsAndFutureRowsCannotCorruptRoute() {
        val extra = listOf(Observation(back, 2, Int.MAX_VALUE), Observation(back, court.lastMs, 500),
            Observation(back.copy(version = "v2"), 3, 500))
        cache = sample.copy(observations = extra + records.reversed())
        assertEquals(200, engine.advise(court, court.lastMs).decision.returnSec)
    }
}
