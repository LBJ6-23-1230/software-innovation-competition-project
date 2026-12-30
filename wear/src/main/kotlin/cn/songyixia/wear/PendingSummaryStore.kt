package cn.songyixia.wear

import android.content.Context
import androidx.core.content.edit
import cn.songyixia.sync.BreakSummary

/** Upper bound before the user must process or abandon an entry. */
const val MAX_PENDING = 5

/**
 * 待发摘要存储（v0.3.0 B3）：独立于当前轮 Snapshot，只存用户主动保留、可发送的 BreakSummary，
 * 绝不自动发送。按 UUID 去重，满 [MAX_PENDING] 条拒绝新增，写失败必须向调用方报告而不是静默覆盖。
 */
interface PendingSummaryStore {
    fun load(): List<BreakSummary>

    /** 持久化 [summary]（按 id 去重）。已满或写失败返回 false。 */
    fun save(summary: BreakSummary): Boolean

    /** 收到 COMMITTED 或 DISCARDED 回执后移除对应待发项。 */
    fun remove(id: String)

    fun clear()
}

/**
 * SharedPreferences 实现。每个摘要用 BreakSummary 的管道编码存一行，避免额外 DTO；读取时逐行
 * decode，坏行跳过（fail-closed）。
 */
class PrefsPendingSummaryStore(context: Context) : PendingSummaryStore {
    private val prefs = context.getSharedPreferences("syx_pending_summary", Context.MODE_PRIVATE)

    override fun load(): List<BreakSummary> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return raw.lineSequence().filter { it.isNotBlank() }
            .mapNotNull { line -> runCatching { BreakSummary.decode(line.encodeToByteArray()) }.getOrNull() }
            .toList()
    }

    override fun save(summary: BreakSummary): Boolean {
        val current = load()
        if (current.any { it.id == summary.id }) return true           // 已存在，去重
        if (current.size >= MAX_PENDING) return false                  // 满，禁止静默覆盖
        return persist((current + summary).map { it.encode().decodeToString() })
    }

    override fun remove(id: String) {
        persist(load().filterNot { it.id == id }.map { it.encode().decodeToString() })
    }

    override fun clear() {
        prefs.edit { remove(KEY) }
    }

    private fun persist(lines: List<String>): Boolean = try {
        prefs.edit { putString(KEY, lines.joinToString("\n")) }
        true
    } catch (_: Exception) {
        false
    }

    private companion object {
        const val KEY = "pending_summaries_v1"
    }
}
