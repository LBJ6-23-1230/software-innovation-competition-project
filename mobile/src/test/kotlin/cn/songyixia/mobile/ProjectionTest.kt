package cn.songyixia.mobile

import cn.songyixia.core.*
import cn.songyixia.mobile.data.contiguousSeq
import cn.songyixia.mobile.data.replayProjection
import cn.songyixia.mobile.data.toAction
import cn.songyixia.sync.*
import org.junit.Assert.*
import org.junit.Test

/**
 * 投影重放（纯逻辑，JVM 可跑）的断言，与 sync 的 Scenario 契约校验互补。
 * 运行：gradlew :mobile:testDebugUnitTest（或根目录 verifyTeam）。
 */
class ProjectionTest {
    private val text = checkNotNull(javaClass.getResourceAsStream("/demo-01.json"))
        .bufferedReader().use { it.readText() }
    private val demo = Scenario(text)

    @Test
    fun `every event maps back to the fixture action`() {
        demo.stream.forEachIndexed { i, e ->
            assertEquals(Demo.script[i].second, e.event.toAction())
        }
    }

    @Test
    fun `replay from stored events reproduces the shared state machine`() {
        assertEquals(Demo.states.last(), replayProjection(Demo.start, demo.stream))
    }

    @Test
    fun `contiguous seq counts only the gap-free prefix`() {
        assertEquals(7, contiguousSeq(listOf(1, 2, 3, 4, 5, 6, 7)))
        assertEquals(4, contiguousSeq(listOf(1, 2, 3, 4, 6, 7)))
        assertEquals(0, contiguousSeq(emptyList()))
    }
}
