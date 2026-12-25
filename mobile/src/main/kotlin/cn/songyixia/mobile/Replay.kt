package cn.songyixia.mobile

import cn.songyixia.core.*
import cn.songyixia.mobile.data.RoomStore
import cn.songyixia.sync.*

data class Snapshot(val count: Int, val state: SessionState, val lastAck: Ack?, val deleted: Boolean) {
    val decision = decide(state, state.lastMs)
}

/**
 * 手机端回放器：事件来源仍是 [Scenario]（demo 样例），但落库改为 [RoomStore] 持久化，
 * 投影从数据库重放得出，重启不再丢失。真实客户端接入后，事件来源换成 [WearTransport]。
 */
class Replay(private val scenario: Scenario, private val store: RoomStore) {

    private suspend fun snapshot(ack: Ack? = null): Snapshot {
        val id = scenario.sessionId
        val deleted = store.isDeleted(id)
        val events = store.contiguousEvents(id)
        return Snapshot(events.size, store.projection(id), ack, deleted)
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

    suspend fun redeliverHome(): Snapshot = snapshot(store.receive(scenario.stream[4]))

    suspend fun delete(): Snapshot {
        store.delete(scenario.sessionId)
        return snapshot()
    }

    suspend fun reset(): Snapshot {
        store.reset()
        return snapshot()
    }
}
