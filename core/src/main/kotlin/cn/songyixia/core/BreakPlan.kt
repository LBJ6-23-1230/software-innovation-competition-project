package cn.songyixia.core

private val totalPresets = setOf(300, 600, 900)
private val reservePresets = setOf(0, 60, 120)

/** A class break in seconds, including the time reserved for the next class. */
data class BreakPlan(val totalSec: Int, val reserveSec: Int) {
    init {
        require(totalSec in totalPresets) { "Unsupported totalSec: $totalSec" }
        require(reserveSec in reservePresets) { "Unsupported reserveSec: $reserveSec" }
    }

    /** Already excludes the reserve. Pass this directly as the session budget. */
    val netSec: Int get() = totalSec - reserveSec

    /** Anchor the deadline at the actual start, never at preview time. */
    fun deadlineMs(startMs: Long): Long = BudgetPolicy.net(startMs, netSec)
}
