package cn.songyixia.mobile

import cn.songyixia.sync.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

internal class TestStore : ReplayStore {
    private var peer = FakeTransport()
    private var deleted = false
    override suspend fun receive(e: Envelope) = peer.receive(e)
    override suspend fun importDemo(stream: List<Envelope>) = stream.map { peer.receive(it) }.last()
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

    @Test fun noticesUseActualCountsAndNeverClaimSuccessAfterDeletion() = runBlocking {
        val first = replay.load()
        assertEquals("回放完成，共 7 条事件", first.importNotice(0, 7))
        assertEquals("已检查，仍为 7 条事件，没有重复记录", replay.load().importNotice(7, 7))
        assertTrue(first.copy(count = 3).importNotice(3, 7).contains("未完成"))
        assertTrue(first.copy(lastAck = Ack("e01", 1, Status.CONFLICT)).importNotice(7, 7).contains("冲突"))
        replay.delete()
        assertTrue(replay.load().importNotice(7, 7).contains("丢弃"))
    }
}
