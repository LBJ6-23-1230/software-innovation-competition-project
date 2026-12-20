package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class TravelReplayTest {
    private val lines = javaClass.getResourceAsStream("/trips.csv")!!.bufferedReader().use { it.readLines() }
    private val rows = TravelReplay.parse(lines)

    @Test fun t09ReplayIsChronologicalPerPersonAndLeg() {
        val results = TravelReplay.replay(rows)
        assertEquals(results, TravelReplay.replay(rows.reversed()))
        assertEquals(15, results.size)
        assertEquals(3, results.count { it.estimate.samples == 0 })
        val last = results.single { it.row.start == 6000000L }
        assertEquals(Estimate(200, 5, 210), last.estimate)
        assertEquals(190, results.single { it.row.owner == "a" && it.row.start == 2000000L }.actual)
        assertEquals(results.filter { it.row.start < 4000000L },
            TravelReplay.replay(rows.filter { it.start < 4000000L }))
    }

    @Test fun unfinishedAndSimultaneousArrivalsNeverTrainThePrediction() {
        val first = rows.first()
        for (start in listOf(first.start + 1, first.observation.atMs)) {
            val later = first.copy(start = start, observation = first.observation.copy(atMs = start + 180000))
            assertEquals(0, TravelReplay.replay(listOf(first, later)).last().estimate.samples)
        }
    }

    @Test fun duplicateAndInconsistentReferenceRejected() {
        assertThrows(IllegalArgumentException::class.java) { TravelReplay.parse(lines + lines.last()) }
        val changed = lines.toMutableList()
        changed[1] = changed[1].replace(",190,", ",195,")
        assertThrows(IllegalArgumentException::class.java) { TravelReplay.parse(changed) }
    }

    @Test fun underestimationIsStrictAndMaeIncludesColdStarts() {
        val result = TravelReplay.replay(rows.take(2))
        assertEquals("ALL,,,,2,1,5.00,5.50,0,1", TravelReplay.summary(result).trim().lines().last())
    }
}
