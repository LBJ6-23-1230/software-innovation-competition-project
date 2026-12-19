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
    fun allowed(s: SessionState, r: RouteCosts?, nowMs: Long) =
        r != null && nowMs < r.validUntilMs && s.routeOpen && s.canLeave &&
            !s.declinedWalk && s.scene != Scene.BEDTIME

    fun point(b: Int, point: Point, r: RouteCosts): Decision {
        val back = if (point == Point.COURT) r.returnSec else requireNotNull(r.farReturnSec)
        val next = if (point == Point.COURT && r.nextSec != null)
            r.nextSec + r.stopSec + requireNotNull(r.farReturnSec) else null
        return when {
            b < back -> Decision(b, Recommendation.INSUFFICIENT, next, back, reason = "RETURN_EXCEEDS_BUDGET")
            next != null && b > next -> Decision(b, Recommendation.CAN_CONTINUE, next, back)
            else -> Decision(b, Recommendation.RETURN_NOW, next, back,
                reason = if (next == null) "END_OF_ROUTE" else "NEXT_LEG_TOO_LONG")
        }
    }
}

fun decide(s: SessionState, nowMs: Long, costs: RouteCosts? = s.route): Decision {
    require(nowMs >= s.lastMs) { "Clock moved backwards" }
    val b = BudgetPolicy.left(s.deadlineMs, nowMs)
    val allowed = RoutePolicy.allowed(s, costs, nowMs)
    val canWalk = s.atOrigin && allowed && costs != null &&
        b > costs.outboundSec + costs.stopSec + costs.returnSec
    return when (s.phase) {
        Phase.FINISHED -> Decision(BudgetPolicy.left(s.deadlineMs, s.lastMs), Recommendation.FINISHED)
        Phase.READY -> Decision(b, if (b == 0) Recommendation.END_ONLY else Recommendation.CHOOSE,
            canWalk = canWalk)
        Phase.OUTBOUND, Phase.RETURNING -> Decision(b, if (allowed && b > 0) Recommendation.ON_ROUTE
            else Recommendation.TIMER_ONLY)
        Phase.AT_POINT -> if (s.point == null || !allowed || costs == null ||
            (s.point == Point.SHADE && costs.farReturnSec == null))
            Decision(b, Recommendation.TIMER_ONLY)
        else RoutePolicy.point(b, s.point, costs)
        Phase.HOME -> {
            val duration = RestPolicy.offer(b)
            Decision(b, if (duration == null) Recommendation.END_ONLY else Recommendation.REST_OFFER,
                restSec = duration, canWalk = canWalk && duration != null)
        }
        Phase.RESTING -> Decision(b,
            if (nowMs >= minOf(s.deadlineMs, requireNotNull(s.restUntilMs))) Recommendation.AWAIT_CONFIRMATION
            else Recommendation.RESTING, canWalk = canWalk)
    }
}
