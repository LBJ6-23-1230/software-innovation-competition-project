package cn.songyixia.core

/** Project trusted local reducer events only, after deduplication, consent and quality checks. */
object TripProjection {
    fun observations(final: SessionState, events: List<DomainEvent>): List<Observation> {
        val route = final.route ?: return emptyList()
        if (final.phase != Phase.FINISHED || final.outcome != Outcome.CONFIRMED ||
            !final.atOrigin || route.origin != final.origin || events.size != final.version ||
            events.lastOrNull()?.type != EventType.SESSION_ENDED ||
            events.last().payload["outcome"] != Outcome.CONFIRMED.name) return emptyList()

        val result = mutableListOf<Observation>()
        var from = final.origin
        var to: String? = null
        var departed = final.startMs
        var previous = final.startMs
        var returned = false
        for ((index, event) in events.withIndex()) {
            if (event.sessionId != final.sessionId || event.seq != index + 1 ||
                event.atMs !in previous..final.lastMs || event.type == EventType.LOCATION_LOST)
                return emptyList()
            previous = event.atMs
            when (event.type) {
                EventType.WALK_STARTED, EventType.LEG_STARTED, EventType.RETURN_STARTED -> {
                    if (to != null || returned) return emptyList()
                    to = when (event.type) {
                        EventType.WALK_STARTED -> {
                            if (event.payload["origin"] != from || from != final.origin) return emptyList()
                            Point.COURT.wire
                        }
                        EventType.LEG_STARTED -> {
                            if (from != Point.COURT.wire || event.payload["target"] != Point.SHADE.wire ||
                                route.nextSec == null) return emptyList()
                            Point.SHADE.wire
                        }
                        else -> {
                            if (event.payload["point"] != from || from == final.origin) return emptyList()
                            final.origin
                        }
                    }
                    // Waits at a landmark end before this departure. Do not subtract them again.
                    departed = event.atMs
                }
                EventType.LANDMARK_CONFIRMED, EventType.RETURN_CONFIRMED -> {
                    val destination = to ?: return emptyList()
                    if (event.type == EventType.RETURN_CONFIRMED) {
                        if (destination != final.origin || event.payload["routeVersion"] != route.version)
                            return emptyList()
                        returned = true
                    } else if (event.payload["point"] != destination) return emptyList()
                    val elapsed = event.atMs - departed
                    if (elapsed !in 1000L..86400000L) return emptyList()
                    val leg = Leg(route.version, from, destination)
                    result += Observation(leg, event.atMs, ((elapsed + 999) / 1000).toInt())
                    from = destination
                    to = null
                }
                else -> Unit
            }
        }
        return if (returned && to == null) result else emptyList()
    }
}
