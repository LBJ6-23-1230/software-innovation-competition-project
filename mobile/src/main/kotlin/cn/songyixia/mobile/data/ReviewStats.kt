package cn.songyixia.mobile.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One natural day of received summaries. [totalSec] accumulates walkSec + quietSec as a Long. */
data class DaySummary(val date: LocalDate, val count: Int, val totalSec: Long)

/** Today's figure plus the last seven natural days (today and the previous six). */
data class ReviewStats(val today: DaySummary, val last7Days: List<DaySummary>)

/**
 * Pure statistics over received watch summaries. A row is attributed to the device-local date of
 * its first receive ([ReviewRow.receivedMs]); re-sends keep receivedMs so they never change the day.
 * Counts by ID (one row per UUID) and totals walkSec + quietSec as a Long. Deleted rows are ignored.
 */
fun reviewStats(rows: List<ReviewRow>, today: LocalDate, zone: ZoneId): ReviewStats {
    val active = rows.filterNot { it.deleted }
    fun dayOf(receivedMs: Long): LocalDate =
        Instant.ofEpochMilli(receivedMs).atZone(zone).toLocalDate()
    fun summarize(date: LocalDate): DaySummary {
        val dayRows = active.filter { dayOf(it.receivedMs) == date }
        return DaySummary(date, dayRows.size, dayRows.sumOf { (it.walkSec + it.quietSec).toLong() })
    }
    val window = (0L..6L).map { today.minusDays(it) }
    return ReviewStats(summarize(today), window.map(::summarize))
}
