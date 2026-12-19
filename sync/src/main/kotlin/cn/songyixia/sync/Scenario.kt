package cn.songyixia.sync

import cn.songyixia.core.*

/** Both entry screens run the same asset through the public reducer, never the expected summary. */
class Scenario(text: String) {
    val stream = Contract.batch(text)
    val frames: List<SessionState> = buildList {
        var current = Demo.start
        add(current)
        require(stream.size == Demo.script.size)
        stream.forEachIndexed { i, e ->
            val step = reduce(current, Demo.script[i].second, e.event.atMs, i)
            val generated = Envelope("e" + (i + 1).toString().padStart(2, '0'), requireNotNull(step.event), 1, 2)
            require(Contract.decode(Contract.encode(generated)) == e) { "Contract mismatch at ${e.eventId}" }
            current = step.state
            add(current)
        }
    }
    val sessionId get() = frames.first().sessionId
    fun frame(index: Int) = frames[index]
}
