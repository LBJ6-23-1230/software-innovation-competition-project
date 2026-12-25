package cn.songyixia.core

/** History is already scoped to one account and one dataset by the caller. */
data class Leg(val version: String, val from: String, val to: String)
data class Observation(
    val leg: Leg, val atMs: Long, val totalSec: Int, val waitSec: Int = 0, val valid: Boolean = true
)
internal fun Observation.usable() =
    valid && waitSec >= 0 && totalSec > waitSec && totalSec - waitSec <= 86400

data class Estimate(val seconds: Int, val samples: Int, val p80: Int?)

object TravelEstimator {
    fun estimate(leg: Leg, referenceSec: Int, beforeMs: Long, history: List<Observation>,
                 enabled: Boolean = true): Estimate {
        require(referenceSec > 0)
        if (!enabled) return Estimate(referenceSec, 0, null)
        val eligible = history.filter {
            it.usable() && it.atMs < beforeMs && it.leg == leg
        }.sortedWith(compareBy<Observation> { it.atMs }.thenBy { it.totalSec - it.waitSec })
        val n = eligible.size
        if (n == 0) return Estimate(referenceSec, 0, null)
        val window = eligible.takeLast(20).map { it.totalSec - it.waitSec }.sorted()
        val p80 = window[(4 * window.size + 4) / 5 - 1]
        val denominator = n + 5L
        val predicted = (5L * referenceSec + n.toLong() * p80 + denominator - 1) / denominator
        return Estimate(predicted.toInt(), n, p80)
    }
}

data class Feedback(
    val targetId: String, val scene: Scene, val activity: Activity, val atMs: Long,
    val relaxed: Boolean?, val willing: Boolean?, val rev: Int = 1, val deleted: Boolean = false
)
data class Ranked(val activity: Activity, val score: Double, val reason: String)
object PreferenceRanker {
    fun score(scene: Scene, activity: Activity, beforeMs: Long, history: List<Feedback>,
              transfer: Boolean = false): Double {
        val active = history.filter { it.targetId.isNotBlank() && it.atMs < beforeMs }
            .groupBy { it.targetId }.values.filterNot { group -> group.any { it.deleted } }
            .mapNotNull { group ->
                val latest = group.maxOf { it.rev }
                // Conflicting copies of one revision must not depend on replay order.
                group.filter { it.rev == latest && it.rev > 0 }.distinct().singleOrNull()
            }.filter { it.activity == activity }
        val local = active.filter { it.scene == scene }
        val relax = local.mapNotNull { it.relaxed }
        val repeat = local.mapNotNull { it.willing }
        val other = active.filter { it.scene != scene }.mapNotNull { it.willing }
        fun smoothed(list: List<Boolean>) = (list.count { it } + 1.0) / (list.size + 2)
        val weight = if (transfer && other.isNotEmpty()) 1.0 else 0.0
        val interest = (repeat.count { it } + 1.0 + weight * smoothed(other)) / (repeat.size + 2 + weight)
        return 0.65 * smoothed(relax) + 0.35 * interest
    }

    fun rank(s: SessionState, nowMs: Long, history: List<Feedback>, wish: Activity? = null,
             learning: Boolean = false, transfer: Boolean = false): List<Ranked> {
        return rankAllowed(s, decide(s, nowMs), nowMs, history, wish, learning, transfer)
    }

    internal fun rankAllowed(s: SessionState, d: Decision, nowMs: Long, history: List<Feedback>,
                             wish: Activity?, learning: Boolean, transfer: Boolean): List<Ranked> {
        if (!s.atOrigin || s.phase !in listOf(Phase.READY, Phase.HOME) || d.remainingSec == 0 ||
            d.recommendation == Recommendation.END_ONLY) return emptyList()
        val available = if (s.phase == Phase.HOME) listOf(Activity.WALK_THEN_REST)
            else listOf(Activity.QUIET, Activity.LISTEN, Activity.WALK).filter { it != Activity.WALK || d.canWalk }
        val ranked = available.map { activity ->
            val score = if (learning) score(s.scene, activity, nowMs, history, transfer) else 0.5
            Ranked(activity, score, when {
                wish == activity -> "EXPLICIT_WISH"
                score != 0.5 -> "HISTORY"
                else -> "DEFAULT"
            })
        }.sortedWith(compareByDescending<Ranked> { it.activity == wish }.thenByDescending { it.score })
        if (ranked.size <= 2) return ranked
        // Prefer one stationary option and one walk, keeping the first choice intact.
        val first = ranked.first()
        val second = ranked.drop(1).firstOrNull {
            (it.activity == Activity.WALK) != (first.activity == Activity.WALK)
        } ?: ranked[1]
        return listOf(first, second)
    }
}
