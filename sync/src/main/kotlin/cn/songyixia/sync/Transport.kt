package cn.songyixia.sync

/** A queued gap is not a receipt. When the gap closes the sender retries each pending ID. */
enum class Status { COMMITTED, GAP, OFFLINE, CONFLICT, DISCARDED }
data class Ack(val eventId: String, val seq: Int, val status: Status)
fun interface Transport { suspend fun send(envelope: Envelope): Ack }

/** Single, synthetic test peer. No disk writes. Replace this with the transactional phone adapter. */
class FakeTransport(private val pairEpoch: Int = 1, private val consentRev: Int = 2) : Transport {
    var connected = true
    private val received = mutableMapOf<String, Envelope>()
    private val ordered = mutableMapOf<String, MutableMap<Int, Envelope>>()
    private val through = mutableMapOf<String, Int>()
    private val tombstones = mutableSetOf<String>()

    override suspend fun send(envelope: Envelope) = receive(envelope)

    @Synchronized
    fun receive(e: Envelope): Ack {
        val id = e.event.sessionId
        val seq = e.event.seq
        fun ack(status: Status) = Ack(e.eventId, seq, status)
        if (!connected) return ack(Status.OFFLINE)
        if (id in tombstones || e.pairEpoch != pairEpoch || e.consentRev != consentRev)
            return ack(Status.DISCARDED)
        val stream = ordered.getOrPut(id) { mutableMapOf() }
        val canonical = Contract.decode(Contract.encode(e))
        if (received[e.eventId]?.let { it != canonical } == true ||
            stream[seq]?.let { it != canonical } == true) return ack(Status.CONFLICT)
        received[e.eventId] = canonical
        stream[seq] = canonical
        var last = through[id] ?: 0
        while (stream.containsKey(last + 1)) last++
        through[id] = last
        return ack(if (seq <= last) Status.COMMITTED else Status.GAP)
    }

    @Synchronized
    fun events(id: String): List<Envelope> = (1..(through[id] ?: 0)).map { ordered.getValue(id).getValue(it) }

    @Synchronized
    fun delete(id: String) {
        tombstones += id
        ordered.remove(id)?.values?.forEach { received.remove(it.eventId) }
        through.remove(id)
    }
}
