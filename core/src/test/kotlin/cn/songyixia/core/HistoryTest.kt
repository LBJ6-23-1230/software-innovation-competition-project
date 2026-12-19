package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    private val leg = Leg("v1", "court", "study")
    private val data = listOf(180, 190, 200, 210, 240).mapIndexed { i, v ->
        Observation(leg, i.toLong(), v + 60, 60)
    }
    private val scene = Scene.CLASS_BREAK
    private val first = Feedback("a", scene, Activity.QUIET, 1, true, true)
    private val second = first.copy(targetId = "b", willing = false)
    private fun score(vararg answers: Feedback) =
        PreferenceRanker.score(scene, Activity.QUIET, 10, answers.toList())

    @Test fun t09TravelNoLeakage() {
        val wrong = listOf(Observation(leg, 10, 900), Observation(leg, 3, 900, valid = false),
            Observation(leg.copy(to = "other"), 3, 900), Observation(leg, 4, 10, 20))
        assertEquals(Estimate(200, 5, 210), TravelEstimator.estimate(leg, 190, 10, data + wrong))
        assertEquals(190, TravelEstimator.estimate(leg, 190, 10, data, false).seconds)
        assertEquals(190, TravelEstimator.estimate(leg, 190, 0, data).seconds)
    }

    @Test fun t09WindowUsesLatestTwenty() {
        val history = (1..30).map { Observation(leg, it.toLong(), it) }.reversed()
        assertEquals(26, TravelEstimator.estimate(leg, 20, 31, history).p80)
    }

    @Test fun t05AnswersAreOptionalAndRevisable() {
        assertEquals(0.6625, score(first, second), 1e-9)
        assertEquals(0.5, score(first.copy(relaxed = null, willing = null)), 1e-9)
        assertEquals(score(second), score(first, second, first.copy(rev = 2, deleted = true)), 1e-9)
        val revised = first.copy(rev = 2, willing = false)
        assertEquals(score(revised), score(revised, first), 1e-9)
        assertEquals(0.5, score(first.copy(activity = Activity.WALK_THEN_REST)), 1e-9)
        assertEquals(0.5, score(first.copy(atMs = 10)), 1e-9)
    }

    @Test fun t09CrossSceneOnlyWithOptIn() {
        val other = first.copy(scene = Scene.STUDY)
        assertEquals(0.5, score(other), 1e-9)
        assertTrue(PreferenceRanker.score(scene, Activity.QUIET, 10, listOf(other), true) > 0.5)
        val ranks = PreferenceRanker.rank(Demo.start, Demo.START_MS, listOf(first), Activity.WALK)
        assertEquals(Activity.WALK, ranks.first().activity)
        assertTrue(ranks.all { it.score == 0.5 })
    }

    @Test fun soloToWalkKeepsDeadline() {
        val start = Demo.start
        val rest = reduce(start, Action.StartRest(180, Activity.LISTEN), start.startMs).state
        val walk = reduce(rest, Action.Walk, start.startMs + 30000).state
        assertEquals(Phase.OUTBOUND, walk.phase)
        assertEquals(2, walk.segments.size)
        assertEquals(start.deadlineMs, walk.deadlineMs)
        assertEquals(walk.lastMs, walk.segments.first().endMs)
    }

    @Test fun endAndExitAreDifferent() {
        val resting = Demo.states[6]
        assertEquals(Outcome.EXITED, reduce(resting, Action.End, resting.lastMs + 5000).state.outcome)
        assertFalse(reduce(Demo.states[4], Action.End, resting.lastMs).accepted)
        assertFalse(reduce(Demo.states[4], Action.Exit, resting.lastMs).state.atOrigin)
        assertEquals(ErrorCode.FINISHED, reduce(Demo.states.last(), Action.Exit, resting.deadlineMs).error)
    }
}
