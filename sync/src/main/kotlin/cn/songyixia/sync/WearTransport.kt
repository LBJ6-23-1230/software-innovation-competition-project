package cn.songyixia.sync

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Resolve again on every user retry. RPC associates each reply with exactly one request. */
class WearTransport(context: Context) {
    private val app = context.applicationContext

    suspend fun send(summary: BreakSummary): Status = try {
        withTimeoutOrNull(8000L) {
            val peer = Wearable.getCapabilityClient(app)
                .getCapability("qinghe_review_v2", CapabilityClient.FILTER_REACHABLE)
                .resultOrNull()?.nodes?.singleOrNull() ?: return@withTimeoutOrNull null
            val response = Wearable.getMessageClient(app)
                .sendRequest(peer.id, BreakSummary.PATH, summary.encode()).resultOrNull()
            response?.let(summary::verify)
        } ?: Status.OFFLINE
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        Status.OFFLINE
    }

    private suspend fun <T> Task<T>.resultOrNull(): T? = suspendCancellableCoroutine { pending ->
        addOnCompleteListener { done ->
            if (pending.isActive) pending.resume(if (done.isSuccessful) done.result else null)
        }
    }
}
