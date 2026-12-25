package cn.songyixia.sync

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.WearableListenerService
import java.util.concurrent.Executors

/** Only the mobile app declares the service and advertises the capability. */
abstract class SummaryListener : WearableListenerService() {
    private val worker = Executors.newSingleThreadExecutor()

    protected abstract fun save(summary: BreakSummary): Status

    final override fun onRequest(nodeId: String, path: String, data: ByteArray): Task<ByteArray>? {
        if (path != BreakSummary.PATH) return null
        val reply = TaskCompletionSource<ByteArray>()
        worker.execute {
            try {
                val summary = BreakSummary.decode(data)
                reply.setResult(summary.receipt(save(summary)))
            } catch (error: Exception) {
                reply.setException(error)
            }
        }
        return reply.task
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
