package cn.songyixia.mobile.data

import cn.songyixia.mobile.ReplayStore
import cn.songyixia.sync.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 手机端事务存储：把 [FakeTransport] 的内存语义（去重、按序、缺口、删除、冲突、离线）
 * 落成 Room 持久化实现。ACK 只在事件写入事务提交后返回。
 *
 * 仅处理 v1 合成事件。手表手动发送的摘要使用独立的 ReviewDatabase。
 */
class RoomStore(
    private val db: EventDatabase,
    private val scenario: Scenario
) : Transport, ReplayStore {

    override suspend fun send(envelope: Envelope): Ack = receive(envelope)

    override suspend fun receive(e: Envelope): Ack = withContext(Dispatchers.IO) {
        db.runInTransaction<Ack> { accept(e) }
    }

    // A single tap commits the entire fixture or rolls back, even after a late conflict.
    override suspend fun importDemo(stream: List<Envelope>): Ack = withContext(Dispatchers.IO) {
        require(stream == scenario.stream)
        try {
            db.runInTransaction<Ack> {
                if (db.control().get(scenario.sessionId)?.deleted == true)
                    return@runInTransaction ack(stream.last(), Status.DISCARDED)
                stream.forEach { event ->
                    val receipt = accept(event)
                    if (receipt.status != Status.COMMITTED) throw Rejected(receipt)
                }
                ack(stream.last(), Status.COMMITTED)
            }
        } catch (failure: Rejected) {
            failure.ack
        }
    }

    private class Rejected(val ack: Ack) : RuntimeException()

    private fun accept(e: Envelope): Ack {
        val id = e.event.sessionId
        val seq = e.event.seq
        if (e.pairEpoch != 1 || e.consentRev != 2) return ack(e, Status.DISCARDED)
        val canonical = Contract.decode(Contract.encode(e))
        // This database accepts only the verified demo stream, including out-of-order retries.
        if (scenario.stream.getOrNull(seq - 1) != canonical) return ack(e, Status.CONFLICT)
        val control = db.control().get(id)
        if (control?.deleted == true) return ack(e, Status.DISCARDED)
        if (control != null &&
            (e.pairEpoch != control.pairEpoch || e.consentRev != control.consentRev)
        ) return ack(e, Status.DISCARDED)

        val existing = db.events().find(e.eventId)
        if (existing != null && Contract.decode(existing.body) != canonical)
            return ack(e, Status.CONFLICT)
        if (existing == null) {
            val row = StoredEvent(e.eventId, id, seq, e.rev, Contract.encode(canonical))
            if (db.events().insert(row) == -1L) return ack(e, Status.CONFLICT)
            db.control().upsert(StoredControl(id, e.pairEpoch, e.consentRev, deleted = false))
        }
        val through = contiguousSeq(db.events().stream(id).map { it.seq })
        return ack(e, if (seq <= through) Status.COMMITTED else Status.GAP)
    }

    /** 已入库且无缺口的连续前缀（与 FakeTransport.events 语义一致）。 */
    override suspend fun contiguousEvents(id: String): List<Envelope> = withContext(Dispatchers.IO) {
        val rows = db.events().stream(id)
        val through = contiguousSeq(rows.map { it.seq })
        rows.filter { it.seq <= through }.map { Contract.decode(it.body) }
    }

    override suspend fun isDeleted(id: String): Boolean = withContext(Dispatchers.IO) {
        db.control().get(id)?.deleted == true
    }

    /** 删除会话：置删除标记并清空事件，之后旧事件重放一律丢弃。 */
    override suspend fun delete(id: String): Unit = withContext(Dispatchers.IO) {
        db.runInTransaction {
            val c = db.control().get(id)
            db.control().upsert(StoredControl(id, c?.pairEpoch ?: 1, c?.consentRev ?: 2, deleted = true))
            db.events().clearSession(id)
        }
    }

    /** 清空测试库。 */
    override suspend fun reset(): Unit = withContext(Dispatchers.IO) {
        db.runInTransaction {
            db.events().clearAll()
            db.control().clearAll()
        }
    }

    private fun ack(e: Envelope, status: Status) = Ack(e.eventId, e.event.seq, status)
}
