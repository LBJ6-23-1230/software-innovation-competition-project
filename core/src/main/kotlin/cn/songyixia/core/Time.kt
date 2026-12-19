package cn.songyixia.core

import kotlin.math.abs

fun interface Clock { fun nowMs(): Long }

data class ClockAnchor(val wallMs: Long, val elapsedMs: Long, val bootId: String) {
    /** null means require user confirmation before reusing the old plan. */
    fun restore(wallNowMs: Long, elapsedNowMs: Long, currentBoot: String): Long? {
        if (bootId.isBlank() || currentBoot != bootId || elapsedNowMs < elapsedMs) return null
        val projected = wallMs + (elapsedNowMs - elapsedMs)
        return projected.takeIf { abs(wallNowMs - it) <= 5_000 }
    }
}

object BudgetPolicy {
    fun net(startMs: Long, seconds: Int): Long {
        require(seconds >= 0)
        return Math.addExact(startMs, seconds * 1000L)
    }
    fun before(nextTaskMs: Long, reserveSec: Int): Long {
        require(reserveSec >= 0)
        return Math.subtractExact(nextTaskMs, reserveSec * 1000L)
    }
    fun left(deadlineMs: Long, nowMs: Long): Int =
        ((deadlineMs - nowMs) / 1000L).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
}

object RestPolicy {
    private val sizes = listOf(180, 90, 60, 20)
    fun offer(remainingSec: Int): Int? = sizes.firstOrNull { it + 10 <= remainingSec }
    fun allowed(durationSec: Int, remainingSec: Int) =
        durationSec in sizes && durationSec + 10 <= remainingSec
}
