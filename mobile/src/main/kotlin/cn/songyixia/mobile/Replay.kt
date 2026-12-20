package cn.songyixia.mobile

import cn.songyixia.core.*
import cn.songyixia.sync.*

data class Snapshot(val count: Int, val state: SessionState, val lastAck: Ack?, val deleted: Boolean) {
    val decision = decide(state, state.lastMs)
}

/** In-memory integration screen only. The Room adapter will implement the same operations. */
class Replay(private val scenario: Scenario) {
    private var peer = FakeTransport()
    private var deleted = false

    private fun snapshot(ack: Ack? = null): Snapshot {
        val count = peer.events(scenario.sessionId).size
        return Snapshot(count, scenario.frame(count), ack, deleted)
    }
    fun next(): Snapshot {
        val index = snapshot().count
        return snapshot(scenario.stream.getOrNull(index)?.let { peer.receive(it) })
    }
    fun load(): Snapshot = snapshot(scenario.stream.map { peer.receive(it) }.last())
    fun redeliverHome(): Snapshot {
        val home = scenario.stream.first { it.event.type == EventType.RETURN_CONFIRMED }
        // Do not queue a future confirmation. Filling its gap would silently skip a tap.
        if (!deleted && snapshot().count < home.event.seq) return snapshot()
        return snapshot(peer.receive(home))
    }
    fun delete(): Snapshot {
        peer.delete(scenario.sessionId)
        deleted = true
        return snapshot()
    }
    fun reset(): Snapshot {
        peer = FakeTransport()
        deleted = false
        return snapshot()
    }
}
