package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class TripProjectionTest {
    private val events = Demo.steps.map { it.event!! }
    private val final = Demo.states.last()

    @Test fun t02QueueIsInSessionButNotInEitherLeg() {
        val observations = TripProjection.observations(final, events)
        assertEquals(listOf(160, 190), observations.map { it.totalSec })
        assertEquals(listOf("court", "study"), observations.map { it.leg.to })
        assertEquals(410000L, final.segments.first().endMs!! - final.startMs)
        assertEquals(60000L, final.segments.last().endMs!! - final.segments.last().startMs)
    }

    @Test fun t06IncompleteMixedDuplicateOrInvalidSessionsTeachNothing() {
        val bad = listOf(events.drop(1), events.reversed(), events + events.last(),
            listOf(events.first().copy(sessionId = "wrong")) + events.drop(1),
            events.map { if (it.seq == 3) it.copy(type = EventType.LOCATION_LOST) else it })
        for (rows in bad) assertTrue(TripProjection.observations(final, rows).isEmpty())
        assertTrue(TripProjection.observations(final.copy(outcome = Outcome.EXITED), events).isEmpty())
        assertTrue(TripProjection.observations(final.copy(route = final.route!!.copy(version = "v2")), events).isEmpty())
    }

    @Test fun confirmedShadeTripUsesThreeSeparateDirections() {
        val actions = listOf(0 to Action.Walk, 160 to Action.Arrive(Point.COURT),
            165 to Action.Continue, 215 to Action.Arrive(Point.SHADE),
            220 to Action.Return, 470 to Action.Home, 471 to Action.End)
        var state = Demo.start
        val rows = actions.map { (elapsed, action) ->
            val step = reduce(state, action, state.startMs + elapsed * 1000L)
            state = step.state
            step.event!!
        }
        val observations = TripProjection.observations(state, rows)
        assertEquals(listOf(160, 50, 250), observations.map { it.totalSec })
        assertEquals(Leg("demo-v1", "shade", "study"), observations.last().leg)
    }
}
