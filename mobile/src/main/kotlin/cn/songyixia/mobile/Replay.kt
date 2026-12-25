package cn.songyixia.mobile

import cn.songyixia.core.*
import cn.songyixia.mobile.data.replayProjection
import cn.songyixia.sync.*

data class Snapshot(val count: Int, val state: SessionState, val lastAck: Ack?, val deleted: Boolean) {
    val decision = decide(state, state.lastMs)
}

interface ReplayStore {
    suspend fun receive(e: Envelope): Ack
    suspend fun contiguousEvents(id: String): List<Envelope>
    suspend fun isDeleted(id: String): Boolean
    suspend fun delete(id: String)
    suspend fun reset()
}

class Replay(private val scenario: Scenario, private val store: ReplayStore) {

    private suspend fun snapshot(ack: Ack? = null): Snapshot {
        val id = scenario.sessionId
        val deleted = store.isDeleted(id)
        val events = store.contiguousEvents(id)
        return Snapshot(events.size, replayProjection(scenario.frame(0), events), ack, deleted)
    }

    /** 读取当前已持久化状态（不改变库）。 */
    suspend fun current(): Snapshot = snapshot()

    suspend fun next(): Snapshot {
        val count = store.contiguousEvents(scenario.sessionId).size
        val next = scenario.stream.getOrNull(count)
        return snapshot(next?.let { store.receive(it) })
    }

    suspend fun load(): Snapshot {
        var last: Ack? = null
        for (e in scenario.stream) last = store.receive(e)
        return snapshot(last)
    }

    suspend fun redeliverHome(): Snapshot {
        val home = scenario.stream.first { it.event.type == EventType.RETURN_CONFIRMED }
        val current = snapshot()
        if (!current.deleted && current.count < home.event.seq) return current
        return snapshot(store.receive(home))
    }

    suspend fun delete(): Snapshot {
        store.delete(scenario.sessionId)
        return snapshot()
    }

    suspend fun reset(): Snapshot {
        store.reset()
        return snapshot()
    }
}
