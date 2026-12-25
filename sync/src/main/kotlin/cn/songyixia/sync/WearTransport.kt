package cn.songyixia.sync

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.gson.JsonParser
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import java.util.concurrent.ConcurrentHashMap

/**
 * 真实传输适配器：基于 Wear OS Data Layer 的 MessageClient，把 [Envelope] 发给表端并
 * 等待表端回传 ACK。与 [FakeTransport] 实现同一 [Transport] 接口、同一 Status/Ack 契约。
 *
 * 约束：
 * - 只负责收发与 JSON 转换，不判断业务是否成功；
 * - 真实往返、回执率、断连恢复由验收成员在配对设备上验证（见 T06），本类只提供结构；
 * - 未解析到可达节点时回 OFFLINE，调用方据此回退到本地持久化 / 重试。
 */
class WearTransport(context: Context) : Transport {

    private val client: MessageClient = Wearable.getMessageClient(context)
    private val capabilityClient: CapabilityClient = Wearable.getCapabilityClient(context)

    @Volatile
    private var nodeId: String? = null

    private val pending = ConcurrentHashMap<String, Continuation<Ack>>()

    private val listener = object : MessageClient.OnMessageReceivedListener {
        override fun onMessageReceived(event: MessageEvent) {
            if (!event.path.startsWith(PATH_ACK)) return
            val ack = runCatching { decodeAck(event.data) }.getOrNull() ?: return
            pending.remove(ack.eventId)?.resume(ack)
        }
    }

    init {
        client.addListener(listener)
    }

    override suspend fun send(envelope: Envelope): Ack = suspendCoroutine { cont ->
        val node = nodeId
        if (node != null) {
            dispatch(envelope, node, cont)
        } else {
            resolveNode { resolved ->
                if (resolved == null) cont.resume(offline(envelope))
                else dispatch(envelope, resolved, cont)
            }
        }
    }

    private fun dispatch(e: Envelope, node: String, cont: Continuation<Ack>) {
        val path = "$PATH_EVENT/${e.event.sessionId}/${e.eventId}"
        val data = Contract.encode(e).toByteArray(Charsets.UTF_8)
        pending[e.eventId] = cont
        client.sendMessage(node, path, data)
            .addOnFailureListener { pending.remove(e.eventId)?.resume(offline(e)) }
    }

    private fun resolveNode(onResolved: (String?) -> Unit) {
        capabilityClient.getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .addOnSuccessListener { info ->
                val id = info.nodes.firstOrNull()?.id
                nodeId = id
                onResolved(id)
            }
            .addOnFailureListener { onResolved(null) }
    }

    private fun offline(e: Envelope) = Ack(e.eventId, e.event.seq, Status.OFFLINE)

    private fun decodeAck(data: ByteArray): Ack {
        val j = JsonParser.parseString(String(data, Charsets.UTF_8)).asJsonObject
        return Ack(j["eventId"].asString, j["seq"].asInt, Status.valueOf(j["status"].asString))
    }

    private companion object {
        const val CAPABILITY = "songyixia"
        const val PATH_EVENT = "/v1/events"
        const val PATH_ACK = "/v1/acks"
    }
}
