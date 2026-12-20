package cn.songyixia.core

/** Bind to the session owner, dataset and consent revision, independent of the supplied cache. */
data class HistoryScope(val owner: String, val dataset: String, val consentRev: Int) {
    init { require(owner.isNotBlank() && dataset.isNotBlank() && consentRev > 0) }
}

/** One immutable, deduplicated snapshot. The repository must exclude erased observations. */
data class HistorySnapshot(
    val scope: HistoryScope,
    val validUntilMs: Long,
    val observations: List<Observation> = emptyList(),
    val feedback: List<Feedback> = emptyList(),
    val learning: Boolean = false,
    val transfer: Boolean = false
)

enum class HistoryMode { OFF, SCOPE_MISMATCH, EXPIRED, ENABLED }

data class Advice(
    val version: Int,
    val decision: Decision,
    val choices: List<Ranked>,
    val estimates: Map<Leg, Estimate>,
    val historyMode: HistoryMode,
    val endFirst: Boolean
)

/** The provider returns the latest local snapshot, or null on revocation or cache miss. */
class DecisionEngine(
    private val scope: HistoryScope? = null,
    private val history: () -> HistorySnapshot? = { null }
) {
    private data class Inputs(
        val mode: HistoryMode, val snapshot: HistorySnapshot?, val costs: RouteCosts?,
        val estimates: Map<Leg, Estimate> = emptyMap()
    )

    private fun inputs(s: SessionState, nowMs: Long): Inputs {
        val h = if (scope == null) null else history()
        val mode = when {
            h == null || !h.learning -> HistoryMode.OFF
            h.scope != scope -> HistoryMode.SCOPE_MISMATCH
            nowMs >= h.validUntilMs -> HistoryMode.EXPIRED
            else -> HistoryMode.ENABLED
        }
        val route = s.route
        if (mode != HistoryMode.ENABLED || h == null) return Inputs(mode, null, route)
        if (route == null || !RoutePolicy.allowed(s, route, nowMs) ||
            s.phase !in listOf(Phase.READY, Phase.AT_POINT, Phase.RESTING, Phase.OUTBOUND) ||
            (s.phase == Phase.READY && !s.atOrigin) ||
            (s.phase == Phase.AT_POINT && s.point == null)) return Inputs(mode, h, route)

        val estimates = mutableMapOf<Leg, Estimate>()
        fun seconds(from: String, to: String, reference: Int): Int {
            val leg = Leg(route.version, from, to)
            val estimate = TravelEstimator.estimate(leg, reference, nowMs, h.observations)
            estimates[leg] = estimate
            return estimate.seconds
        }
        val court = Point.COURT.wire
        val shade = Point.SHADE.wire
        val costs = route.copy(
            outboundSec = seconds(s.origin, court, route.outboundSec),
            returnSec = seconds(court, s.origin, route.returnSec),
            nextSec = route.nextSec?.let { seconds(court, shade, it) },
            farReturnSec = route.farReturnSec?.let { seconds(shade, s.origin, it) }
        )
        return Inputs(mode, h, costs, estimates)
    }

    fun advise(state: SessionState, nowMs: Long, wish: Activity? = null): Advice {
        val input = inputs(state, nowMs)
        val decision = decide(state, nowMs, input.costs)
        val h = input.snapshot
        val choices = PreferenceRanker.rankAllowed(state, decision, nowMs, h?.feedback.orEmpty(),
            wish, h != null, h?.transfer == true)
        val combo = choices.firstOrNull { it.activity == Activity.WALK_THEN_REST }
        val endFirst = decision.recommendation == Recommendation.END_ONLY ||
            (combo != null && combo.score < 0.5 && wish != combo.activity)
        return Advice(state.version, decision, choices, input.estimates, input.mode, endFirst)
    }

    /** A null result suspends the old plan, including its reminders, until manual review. */
    fun recover(state: SessionState, anchor: ClockAnchor, wallMs: Long, elapsedMs: Long,
                bootId: String): Advice? {
        val now = anchor.restore(wallMs, elapsedMs, bootId) ?: return null
        if (now < state.lastMs) return null
        return advise(state, now)
    }

    /** Recheck costs at click time. Never persist adjusted costs as priors. */
    fun apply(state: SessionState, action: Action, nowMs: Long, expectedVersion: Int): Transition {
        val costs = if (action == Action.Walk || action == Action.Continue || action == Action.WaitHere ||
            action is Action.Arrive) inputs(state, nowMs).costs else state.route
        return reduceWithCosts(state, action, nowMs, expectedVersion, costs)
    }
}
