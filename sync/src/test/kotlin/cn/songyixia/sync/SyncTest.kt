package cn.songyixia.sync

import cn.songyixia.core.*
import org.junit.Assert.*
import org.junit.Test

class SyncTest {
    private val text = checkNotNull(javaClass.getResourceAsStream("/demo-01.json")).bufferedReader().use { it.readText() }
    private val demo = Scenario(text)
    private val peer = FakeTransport()

    @Test fun contractAndReducerMatchEveryField() {
        assertEquals(Demo.states, demo.frames)
        assertEquals(7, demo.stream.size)
        assertEquals("e05", demo.stream[4].eventId)
        assertEquals(70L, demo.stream[4].event.payload["remainingSec"])
        demo.stream.forEach { assertEquals(it, Contract.decode(Contract.encode(it))) }
    }

    @Test fun t06DuplicateAndLostAck() {
        repeat(2) { demo.stream.forEach { assertEquals(Status.COMMITTED, peer.receive(it).status) } }
        assertEquals(demo.stream, peer.events(demo.sessionId))
        assertEquals(2, demo.frame(7).segments.size)
    }

    @Test fun t06DisconnectGapAndReplay() {
        peer.connected = false
        assertEquals(Status.OFFLINE, peer.receive(demo.stream.first()).status)
        peer.connected = true
        val order = listOf(0, 1, 2, 3, 5, 6)
        order.forEach { peer.receive(demo.stream[it]) }
        assertEquals(4, peer.events(demo.sessionId).size)
        assertEquals(Status.GAP, peer.receive(demo.stream[5]).status)
        peer.receive(demo.stream[4])
        assertEquals(demo.stream, peer.events(demo.sessionId))
        assertEquals(Status.COMMITTED, peer.receive(demo.stream[5]).status)
    }

    @Test fun t06TombstoneAndConsentWin() {
        val e = demo.stream.first()
        assertEquals(Status.DISCARDED, peer.receive(e.copy(consentRev = 1)).status)
        assertEquals(Status.DISCARDED, peer.receive(e.copy(pairEpoch = 2)).status)
        demo.stream.forEach { peer.receive(it) }
        peer.delete(demo.sessionId)
        demo.stream.forEach { assertEquals(Status.DISCARDED, peer.receive(it).status) }
        assertTrue(peer.events(demo.sessionId).isEmpty())
    }

    @Test fun conflictingBodyOrSequenceNeverOverwrites() {
        val e = demo.stream.first()
        peer.receive(e)
        assertEquals(Status.CONFLICT, peer.receive(e.copy(eventId = "other")).status)
        assertEquals(Status.CONFLICT, peer.receive(e.copy(event = e.event.copy(atMs = 0))).status)
        assertEquals(e, peer.events(demo.sessionId).single())
    }

    @Test fun rejectUnknownSchemaAndInvalidData() {
        val json = Contract.encode(demo.stream.first())
        listOf(json.replace("\"schema\":1", "\"schema\":2"), json.replace("synthetic", "real"),
            json.replace("WALK_STARTED", "NEW_EVENT"), json.replace("480", "-1")).forEach {
            assertTrue(runCatching { Contract.decode(it) }.isFailure)
        }
    }
}
