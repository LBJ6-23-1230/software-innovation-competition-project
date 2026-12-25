package cn.songyixia.sync

import cn.songyixia.core.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class BreakSummaryTest {
    private val id = UUID.randomUUID().toString()
    private val summary = BreakSummary.from(Demo.states.last().copy(sessionId = id))

    @Test fun finishedSummaryIsMinimalAndRoundTrips() {
        assertEquals("$id|410|60|CONFIRMED", summary.encode().decodeToString())
        assertEquals(summary, BreakSummary.decode(summary.encode()))
        assertThrows(IllegalArgumentException::class.java) { BreakSummary.from(Demo.states[1]) }
    }

    @Test fun corruptAndOversizeRecordsFailClosed() {
        listOf("foo|1|2|EXITED", "$id|-1|2|EXITED", "$id|1|2|UNKNOWN", "$id|1|2|EXITED|more",
            "$id|86400|1|EXITED", "0".repeat(81)).forEach {
            assertThrows(IllegalArgumentException::class.java) { BreakSummary.decode(it.encodeToByteArray()) }
        }
    }

    @Test fun mismatchedAndMalformedAcksAreNotSuccess() {
        val ack = summary.receipt(Status.COMMITTED)
        assertEquals(Status.COMMITTED, summary.verify(ack))
        assertEquals(Status.DISCARDED, summary.verify(summary.receipt(Status.DISCARDED)))
        assertEquals(Status.OFFLINE, summary.copy(id = UUID.randomUUID().toString()).verify(ack))
        assertEquals(Status.OFFLINE, summary.verify(byteArrayOf()))
    }
}
