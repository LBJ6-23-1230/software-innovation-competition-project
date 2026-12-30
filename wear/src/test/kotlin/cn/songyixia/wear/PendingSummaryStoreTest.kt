package cn.songyixia.wear

import cn.songyixia.core.Outcome
import cn.songyixia.sync.BreakSummary
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** 内存版 PendingSummaryStore，可模拟写失败。 */
class FakePendingStore : PendingSummaryStore {
    var failWrites = false
    val saved = mutableListOf<BreakSummary>()
    override fun load() = saved.toList()
    override fun save(summary: BreakSummary): Boolean {
        if (failWrites) return false
        if (saved.any { it.id == summary.id }) return true
        if (saved.size >= MAX_PENDING) return false
        saved += summary
        return true
    }
    override fun remove(id: String) { saved.removeAll { it.id == id } }
    override fun clear() { saved.clear() }
}

class PendingSummaryStoreTest {
    private fun summary(id: String = UUID.randomUUID().toString()) =
        BreakSummary(id, 32, 18, Outcome.EXITED)

    @Test fun dedupsByUuid() {
        val store = FakePendingStore()
        val s = summary()
        assertTrue(store.save(s))
        assertTrue(store.save(s))                      // 同 id 再存 → 去重，仍成功
        assertEquals(1, store.load().size)
    }

    @Test fun capacityFiveRejectsNew() {
        val store = FakePendingStore()
        repeat(MAX_PENDING) { assertTrue(store.save(summary())) }
        assertFalse(store.save(summary()))             // 第 6 条 → 满，拒绝
        assertEquals(MAX_PENDING, store.load().size)
    }

    @Test fun writeFailureReportsFalseWithoutSaving() {
        val store = FakePendingStore()
        store.failWrites = true
        assertFalse(store.save(summary()))
        assertTrue(store.load().isEmpty())
    }

    @Test fun removeOnlyDropsTheTarget() {
        val store = FakePendingStore()
        val a = summary()
        val b = summary()
        store.save(a)
        store.save(b)
        store.remove(a.id)
        assertEquals(listOf(b.id), store.load().map { it.id })
    }

    @Test fun clearRemovesAll() {
        val store = FakePendingStore()
        store.save(summary())
        store.save(summary())
        store.clear()
        assertTrue(store.load().isEmpty())
    }
}
