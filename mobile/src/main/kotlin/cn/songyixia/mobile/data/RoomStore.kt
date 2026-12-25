package cn.songyixia.mobile.data

import cn.songyixia.core.SessionState
import cn.songyixia.sync.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 手机端事务存储：把 [FakeTransport] 的内存语义（去重、按序、缺口、删除、冲突、离线）
 * 落成 Room 持久化实现。ACK 只在事件写入事务提交后返回。
 *
 * 注意：本类实现 [Transport]，供 [cn.songyixia.mobile.Replay] 使用；真实对端走
 * [WearTransport]，两者语义一致（同一 Status / Ack 契约）。
 */
class RoomStore(
    private val db: EventDatabase,
    private val initial: SessionState
) : Transport {

    override suspend fun send(envelope: Envelope): Ack = receive(envelope)

    suspend fun receive(e: Envelope): Ack = withContext(Dispatchers.IO) {
        val id = e.event.sessionId
        val seq = e.event.seq
        val canonical = Contract.decode(Contract.encode(e))
        db.runInTransaction<Ack> {
            val control = db.control().get(id)
            if (control?.deleted == true) return@runInTransaction ack(e, Status.DISCARDED)
            if (control != null &&
                (e.pairEpoch != control.pairEpoch || e.consentRev != control.consentRev)
            ) return@runInTransaction ack(e, Status.DISCARDED)

            val existing = db.events().find(e.eventId)
            if (existing != null) {
                return@runInTransaction ack(e,
                    if (existing.body == Contract.encode(canonical)) Status.COMMITTED else Status.CONFLICT)
            }
            val atSeq = db.events().findBySeq(id, seq)
            if (atSeq != null && atSeq.eventId != e.eventId) {
                return@runInTransaction ack(e, Status.CONFLICT)
            }

            db.events().insert(StoredEvent(e.eventId, id, seq, e.rev, Contract.encode(canonical)))
            db.control().upsert(StoredControl(id, e.pairEpoch, e.consentRev, deleted = false))

            val through = contiguousSeq(db.events().stream(id).map { it.seq })
            ack(e, if (seq <= through) Status.COMMITTED else Status.GAP)
        }
    }

    /** 已入库且无缺口的连续前缀（与 FakeTransport.events 语义一致）。 */
    suspend fun contiguousEvents(id: String): List<Envelope> = withContext(Dispatchers.IO) {
        val rows = db.events().stream(id)
        val through = contiguousSeq(rows.map { it.seq })
        rows.filter { it.seq <= through }.map { Contract.decode(it.body) }
    }

    /** 从已入库事件重放会话投影。 */
    suspend fun projection(id: String): SessionState =
        replayProjection(initial, contiguousEvents(id))

    suspend fun isDeleted(id: String): Boolean = withContext(Dispatchers.IO) {
        db.control().get(id)?.deleted == true
    }

    /** 删除会话：置删除标记并清空事件，之后旧事件重放一律丢弃。 */
    suspend fun delete(id: String): Unit = withContext(Dispatchers.IO) {
        db.runInTransaction {
            val c = db.control().get(id)
            db.control().upsert(StoredControl(id, c?.pairEpoch ?: 1, c?.consentRev ?: 2, deleted = true))
            db.events().clearSession(id)
        }
    }

    /** 清空测试库。 */
    suspend fun reset(): Unit = withContext(Dispatchers.IO) {
        db.runInTransaction {
            db.events().clearAll()
            db.control().clearAll()
        }
    }

    private fun ack(e: Envelope, status: Status) = Ack(e.eventId, e.event.seq, status)
}
