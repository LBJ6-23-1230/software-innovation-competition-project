package cn.songyixia.core

enum class Recommendation {
    CHOOSE, CAN_CONTINUE, RETURN_NOW, INSUFFICIENT, TIMER_ONLY, ON_ROUTE,
    REST_OFFER, RESTING, END_ONLY, AWAIT_CONFIRMATION, FINISHED
}
data class Decision(
    val remainingSec: Int,
    val recommendation: Recommendation,
    val continueSec: Int? = null,
    val returnSec: Int? = null,
    val restSec: Int? = null,
    val canWalk: Boolean = false,
    val reason: String = recommendation.name
)

object RoutePolicy {
    fun blockedBy(s: SessionState, r: RouteCosts?, nowMs: Long): String? = when {
        s.scene == Scene.BEDTIME -> "BEDTIME"
        !s.canLeave -> "CANNOT_LEAVE"
        s.declinedWalk -> "DECLINED"
        !s.routeOpen -> "CLOSED"
        r == null -> "NO_ROUTE"
        r.origin != s.origin -> "ORIGIN_MISMATCH"
        nowMs >= r.validUntilMs -> "EXPIRED"
        else -> null
    }

    fun allowed(s: SessionState, r: RouteCosts?, nowMs: Long) = blockedBy(s, r, nowMs) == null

    fun point(b: Int, point: Point, r: RouteCosts): Decision {
        val back = if (point == Point.COURT) r.returnSec else requireNotNull(r.farReturnSec)
        val next = if (point == Point.COURT && r.nextSec != null)
            r.nextSec + r.stopSec + requireNotNull(r.farReturnSec) else null
        return when {
            b < back -> Decision(b, Recommendation.INSUFFICIENT, next, back, reason = "RETURN_EXCEEDS_BUDGET")
            next != null && b > back && b > next -> Decision(b, Recommendation.CAN_CONTINUE, next, back)
            else -> Decision(b, Recommendation.RETURN_NOW, next, back,
                reason = when {
                    b == back -> "NO_RETURN_MARGIN"
                    next == null -> "END_OF_ROUTE"
                    else -> "NEXT_LEG_TOO_LONG"
                })
        }
    }
}

fun decide(s: SessionState, nowMs: Long, costs: RouteCosts? = s.route): Decision {
    require(nowMs >= s.lastMs) { "Clock moved backwards" }
    val b = BudgetPolicy.left(s.deadlineMs, nowMs)
    val allowed = RoutePolicy.allowed(s, costs, nowMs)
    val canStart = s.phase == Phase.READY || (s.phase == Phase.RESTING &&
        nowMs < requireNotNull(s.restUntilMs) && s.segments.none { it.activity == Activity.WALK })
    val canWalk = canStart && s.atOrigin && allowed && costs != null &&
        b > costs.outboundSec + costs.stopSec + costs.returnSec
    return when (s.phase) {
        Phase.FINISHED -> Decision(BudgetPolicy.left(s.deadlineMs, s.lastMs), Recommendation.FINISHED)
        Phase.READY -> Decision(b, when {
            b == 0 -> Recommendation.END_ONLY
            !s.atOrigin -> Recommendation.TIMER_ONLY
            else -> Recommendation.CHOOSE
        },
            canWalk = canWalk, reason = when {
                b == 0 -> "END_ONLY"
                !s.atOrigin -> "UNKNOWN_ORIGIN"
                canWalk -> "CHOOSE"
                else -> RoutePolicy.blockedBy(s, costs, nowMs) ?: "ROUND_TRIP_TOO_LONG"
            })
        Phase.OUTBOUND, Phase.RETURNING -> {
            val known = s.phase == Phase.OUTBOUND || s.returnFromKnownPoint
            Decision(b, if (known && allowed && b > 0) Recommendation.ON_ROUTE else Recommendation.TIMER_ONLY)
        }
        Phase.AT_POINT -> when {
            s.point == null -> Decision(b, Recommendation.TIMER_ONLY, reason = "UNKNOWN_POINT")
            !allowed || costs == null -> Decision(b, Recommendation.TIMER_ONLY,
                reason = RoutePolicy.blockedBy(s, costs, nowMs) ?: "NO_ROUTE")
            s.point == Point.SHADE && costs.farReturnSec == null ->
                Decision(b, Recommendation.TIMER_ONLY, reason = "MISSING_LEG")
            else -> RoutePolicy.point(b, s.point, costs)
        }
        Phase.HOME -> {
            val duration = RestPolicy.offer(b)
            Decision(b, if (duration == null) Recommendation.END_ONLY else Recommendation.REST_OFFER,
                restSec = duration)
        }
        Phase.RESTING -> Decision(b,
            if (nowMs >= minOf(s.deadlineMs, requireNotNull(s.restUntilMs))) Recommendation.AWAIT_CONFIRMATION
            else Recommendation.RESTING, canWalk = canWalk)
    }
}
