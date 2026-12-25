package cn.songyixia.mobile

import cn.songyixia.sync.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

internal class TestStore : ReplayStore {
    private var peer = FakeTransport()
    private var deleted = false
    override suspend fun receive(e: Envelope) = peer.receive(e)
    override suspend fun contiguousEvents(id: String) = peer.events(id)
    override suspend fun isDeleted(id: String) = deleted
    override suspend fun delete(id: String) { peer.delete(id); deleted = true }
    override suspend fun reset() { peer = FakeTransport(); deleted = false }
}

class ReplayTest {
    private val replay = Replay(Scenario(checkNotNull(javaClass.getResourceAsStream("/demo-01.json"))
        .bufferedReader().use { it.readText() }), TestStore())

    @Test fun independentImportTwice() = runBlocking {
        repeat(2) {
            val row = replay.load()
            assertEquals(7, row.count)
            assertEquals(2, row.state.segments.size)
            assertEquals(10, row.decision.remainingSec)
        }
        assertEquals(7, replay.redeliverHome().count)
    }

    @Test fun resetIsExplicit() = runBlocking {
        replay.load()
        replay.delete()
        assertEquals(Status.DISCARDED, replay.load().lastAck?.status)
        assertEquals(0, replay.redeliverHome().count)
        replay.reset()
        assertEquals(1, replay.next().count)
    }
}
