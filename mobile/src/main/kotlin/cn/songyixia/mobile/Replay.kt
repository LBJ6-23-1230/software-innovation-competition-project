package cn.songyixia.mobile

import cn.songyixia.core.*
import cn.songyixia.mobile.data.replayProjection
import cn.songyixia.sync.*

data class Snapshot(val count: Int, val state: SessionState, val lastAck: Ack?, val deleted: Boolean) {
    val decision = decide(state, state.lastMs)
}

internal fun Snapshot.importNotice(previous: Int, expected: Int): String = when {
    deleted || lastAck?.status == Status.DISCARDED -> "记录已删除，重放已丢弃"
    lastAck?.status == Status.CONFLICT -> "记录存在冲突，未覆盖"
    lastAck?.status != Status.COMMITTED || count != expected -> "导入未完成，已确认 $count / $expected 条"
    previous == count -> "已检查，仍为 ${count} 条事件，没有重复记录"
    else -> "回放完成，共 ${count} 条事件"
}

interface ReplayStore {
    suspend fun receive(e: Envelope): Ack
    suspend fun importDemo(stream: List<Envelope>): Ack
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

    suspend fun load(): Snapshot = snapshot(store.importDemo(scenario.stream))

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
