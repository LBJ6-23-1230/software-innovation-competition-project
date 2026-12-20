package cn.songyixia.core

/** One accepted action emits one event. A rejected tap never changes the stored state. */
fun reduce(s: SessionState, action: Action, nowMs: Long, expectedVersion: Int = s.version): Transition =
    reduceWithCosts(s, action, nowMs, expectedVersion, s.route)

internal fun reduceWithCosts(s: SessionState, action: Action, nowMs: Long, expectedVersion: Int,
                             costs: RouteCosts?): Transition {
    fun reject(code: ErrorCode = ErrorCode.INVALID_ACTION) = Transition(s, error = code)
    if (expectedVersion != s.version) return reject(ErrorCode.STALE)
    if (nowMs < s.lastMs) return reject(ErrorCode.CLOCK_REVERSED)
    if (s.phase == Phase.FINISHED) return reject(ErrorCode.FINISHED)
    val d = decide(s, nowMs, costs)
    val next = s.copy(version = s.version + 1, lastMs = nowMs,
        waitSinceMs = if (action is Action.ChangeDeadline) s.waitSinceMs else null)
    fun emit(state: SessionState, type: EventType, vararg fields: Pair<String, Any>): Transition {
        val payload = mapOf(
            "elapsedSec" to (nowMs - s.startMs) / 1000,
            "remainingSec" to BudgetPolicy.left(state.deadlineMs, nowMs)
        ) + fields
        return Transition(state, DomainEvent(s.sessionId, state.version, nowMs, type, payload))
    }
    fun close() = s.segments.map { if (it.endMs == null) it.copy(endMs = nowMs) else it }
    return when (action) {
        Action.Walk -> {
            if (!d.canWalk) return reject()
            emit(next.copy(phase = Phase.OUTBOUND, atOrigin = false, target = Point.COURT,
                point = null, restUntilMs = null, segments = close() + Segment(Activity.WALK, nowMs)),
                EventType.WALK_STARTED, "scene" to s.scene.name, "origin" to s.origin,
                "budgetSec" to BudgetPolicy.left(s.deadlineMs, s.startMs),
                "reserveSec" to s.reserveSec, "deadlineMs" to s.deadlineMs)
        }
        Action.DeclineWalk -> {
            if (!s.atOrigin || s.declinedWalk) return reject()
            emit(next.copy(declinedWalk = true), EventType.WALK_DECLINED)
        }
        is Action.Arrive -> {
            if (s.phase != Phase.OUTBOUND || action.point != s.target) return reject()
            val arrived = next.copy(phase = Phase.AT_POINT, point = action.point, waitSinceMs = nowMs)
            emit(arrived, EventType.LANDMARK_CONFIRMED, "point" to action.point.wire,
                "canContinue" to (decide(arrived, nowMs, costs).recommendation == Recommendation.CAN_CONTINUE))
        }
        Action.WaitHere -> {
            if (s.phase != Phase.AT_POINT || s.point == null) return reject()
            val since = s.waitSinceMs ?: s.lastMs
            val seconds = (nowMs - since) / 1000
            emit(next.copy(waitSinceMs = since + seconds * 1000), EventType.STILL_HERE,
                "point" to s.point.wire, "waitSec" to seconds,
                "canContinue" to (d.recommendation == Recommendation.CAN_CONTINUE))
        }
        Action.Continue -> {
            if (d.recommendation != Recommendation.CAN_CONTINUE) return reject()
            emit(next.copy(phase = Phase.OUTBOUND, target = Point.SHADE, point = null),
                EventType.LEG_STARTED, "target" to Point.SHADE.wire)
        }
        Action.Return -> {
            if (s.phase !in listOf(Phase.AT_POINT, Phase.OUTBOUND)) return reject()
            emit(next.copy(phase = Phase.RETURNING, point = null, returnFromKnownPoint = s.point != null), EventType.RETURN_STARTED,
                "point" to (s.point?.wire ?: "unknown"))
        }
        Action.Lost -> {
            if (s.phase !in listOf(Phase.AT_POINT, Phase.OUTBOUND, Phase.RETURNING)) return reject()
            emit(next.copy(phase = Phase.AT_POINT, point = null), EventType.LOCATION_LOST)
        }
        Action.Home -> {
            if (s.atOrigin || s.phase !in listOf(Phase.OUTBOUND, Phase.AT_POINT, Phase.RETURNING)) return reject()
            emit(next.copy(phase = Phase.HOME, point = null, atOrigin = true, segments = close()),
                EventType.RETURN_CONFIRMED, "routeVersion" to (s.route?.version ?: "unknown"))
        }
        is Action.StartRest -> {
            if (!s.atOrigin || s.phase !in listOf(Phase.HOME, Phase.READY) ||
                action.kind !in listOf(Activity.QUIET, Activity.LISTEN)) return reject()
            val seconds = action.durationSec
            if (seconds !in 1..d.remainingSec ||
                (s.phase == Phase.HOME && !RestPolicy.allowed(seconds, d.remainingSec)))
                return reject(ErrorCode.NO_BUDGET)
            val extra = if (action.kind == Activity.QUIET) emptyArray()
                else arrayOf("kind" to action.kind.name)
            emit(next.copy(phase = Phase.RESTING, restUntilMs = BudgetPolicy.net(nowMs, seconds),
                segments = s.segments + Segment(action.kind, nowMs)),
                EventType.REST_STARTED, "durationSec" to seconds, *extra)
        }
        is Action.ChangeDeadline -> {
            if (action.reason.isBlank() || action.deadlineMs < s.startMs || action.deadlineMs == s.deadlineMs)
                return reject()
            if (action.deadlineMs > s.deadlineMs && !action.confirmed)
                return reject(ErrorCode.NEED_CONFIRMATION)
            // A shortened session also shortens the current rest. A later extension
            // must never revive a timer that has already reached its end.
            val restEnd = s.restUntilMs?.let { minOf(it, action.deadlineMs) }
            emit(next.copy(deadlineMs = action.deadlineMs, restUntilMs = restEnd), EventType.DEADLINE_CHANGED,
                "deadlineMs" to action.deadlineMs, "reason" to action.reason)
        }
        Action.Exit, Action.End -> {
            if (action == Action.End && (!s.atOrigin || s.segments.isEmpty())) return reject()
            val outcome = when {
                action == Action.Exit -> Outcome.EXITED
                nowMs > s.deadlineMs -> Outcome.TIMEOUT
                s.phase == Phase.RESTING && nowMs < requireNotNull(s.restUntilMs) -> Outcome.EXITED
                else -> Outcome.CONFIRMED
            }
            emit(next.copy(phase = Phase.FINISHED, outcome = outcome, segments = close(), restUntilMs = null),
                EventType.SESSION_ENDED, "outcome" to outcome.name)
        }
    }
}
