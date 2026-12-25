package cn.songyixia.wear

import cn.songyixia.core.Action
import cn.songyixia.core.Demo
import cn.songyixia.core.reduce
import org.junit.Assert.*
import org.junit.Test

class WatchPageTest {
    @Test fun t02RemainingFollowsTheFixture() {
        // T02: 余量依次 480 → 320 → 260 → 260 → 70 → 70 → 10，两段只计一次会话。
        val times = Demo.states.drop(1).map { watchPage(it).time }
        assertEquals(listOf("余 480 秒", "余 320 秒", "余 260 秒", "余 260 秒",
            "余 70 秒", "余 70 秒", "余 10 秒"), times)
    }

    @Test fun restIsHiddenUntilHome() {
        val pages = Demo.states.map(::watchPage)
        assertEquals("建议折返", pages[3].title)
        // 未回座前的任何页面都不出现静休按钮。
        assertFalse(pages.take(5).any { it.primary?.contains("安静") == true })
        assertEquals("安静 60 秒", pages[5].primary)
        assertEquals("余 10 秒", pages.last().time)
    }

    @Test fun unknownLandmarkHidesContinueAndRest() {
        // 已到中庭后失去位置：只给「返回」，不给「继续」和「静休」。
        val atPoint = Demo.states[2]
        val lost = reduce(atPoint, Action.Lost, atPoint.lastMs + 1000).state
        val page = watchPage(lost)
        assertEquals("停止扩展路线", page.title)
        assertEquals("返回", page.primary)
        assertFalse(page.primary?.contains("安静") == true || page.primary?.contains("继续") == true)
    }

    @Test fun readyOffersWalkAndDecline() {
        val ready = watchPage(Demo.start)
        assertEquals("松一下", ready.title)
        assertEquals("出发去中庭", ready.primary)
        assertEquals("本轮不走了", ready.secondary)
    }
}
