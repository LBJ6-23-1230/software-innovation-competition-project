package cn.songyixia.mobile

import cn.songyixia.mobile.data.ReviewRow
import cn.songyixia.mobile.data.reviewStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class ReviewStatsTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 30)

    private fun row(id: String, walkSec: Int, quietSec: Int, receivedMs: Long, deleted: Boolean = false) =
        ReviewRow(id, walkSec, quietSec, "CONFIRMED", receivedMs, deleted)

    private fun msAt(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `empty database reports zero for today and every recent day`() {
        val stats = reviewStats(emptyList(), today, zone)
        assertEquals(0, stats.today.count)
        assertEquals(0L, stats.today.totalSec)
        assertEquals(7, stats.last7Days.size)
        assertTrue(stats.last7Days.all { it.count == 0 && it.totalSec == 0L })
    }

    @Test
    fun `same-day summaries accumulate count and duration`() {
        val rows = listOf(
            row("11111111-1111-4111-8111-111111111111", 32, 18, msAt(today, 9)),
            row("22222222-2222-4222-8222-222222222222", 15, 0, msAt(today, 10)),
        )
        val stats = reviewStats(rows, today, zone)
        assertEquals(2, stats.today.count)
        assertEquals(65L, stats.today.totalSec)
    }

    @Test
    fun `cross-day rows group by first receive day within a seven-day window`() {
        val rows = listOf(
            row("11111111-1111-4111-8111-111111111111", 32, 18, msAt(today, 9)),
            row("22222222-2222-4222-8222-222222222222", 15, 0, msAt(today.minusDays(1), 9)),
            row("33333333-3333-4333-8333-333333333333", 10, 5, msAt(today.minusDays(6), 9)),
            row("44444444-4444-4444-8444-444444444444", 7, 3, msAt(today.minusDays(7), 9)),
        )
        val stats = reviewStats(rows, today, zone)
        assertEquals(1, stats.today.count)
        assertEquals(50L, stats.today.totalSec)
        assertEquals(1, stats.last7Days[1].count)
        assertEquals(15L, stats.last7Days[1].totalSec)
        assertEquals(1, stats.last7Days[6].count)
        assertEquals(15L, stats.last7Days[6].totalSec)
        // The row from eight days ago falls outside the window.
        assertEquals(3, stats.last7Days.sumOf { it.count })
        assertEquals(80L, stats.last7Days.sumOf { it.totalSec })
    }

    @Test
    fun `deleted rows never contribute`() {
        val rows = listOf(
            row("11111111-1111-4111-8111-111111111111", 32, 18, msAt(today, 9)),
            row("22222222-2222-4222-8222-222222222222", 15, 0, msAt(today, 10), deleted = true),
        )
        val stats = reviewStats(rows, today, zone)
        assertEquals(1, stats.today.count)
        assertEquals(50L, stats.today.totalSec)
    }

    @Test
    fun `a resent summary keeps its first receive day`() {
        val rows = listOf(
            row("11111111-1111-4111-8111-111111111111", 32, 18, msAt(today.minusDays(1), 9)),
        )
        val stats = reviewStats(rows, today, zone)
        assertEquals(0, stats.today.count)
        assertEquals(1, stats.last7Days[1].count)
        assertEquals(50L, stats.last7Days[1].totalSec)
    }

    @Test
    fun `timezone decides which natural day a receipt belongs to`() {
        val utc = ZoneOffset.UTC
        // 23:30 UTC on 12/29 is already 07:30 on 12/30 in Shanghai.
        val instant = LocalDate.of(2026, 12, 29).atTime(23, 30).toInstant(utc).toEpochMilli()
        val row = row("11111111-1111-4111-8111-111111111111", 32, 18, instant)
        assertEquals(1, reviewStats(listOf(row), today, zone).today.count)
        assertEquals(0, reviewStats(listOf(row), today, utc).today.count)
    }

    @Test
    fun `duration accumulates as a long without overflow`() {
        val rows = listOf(
            row("11111111-1111-4111-8111-111111111111", 3600, 3600, msAt(today, 9)),
            row("22222222-2222-4222-8222-222222222222", 3600, 3600, msAt(today, 10)),
        )
        assertEquals(14400L, reviewStats(rows, today, zone).today.totalSec)
    }
}
