package cn.songyixia.wear

import cn.songyixia.core.Demo
import org.junit.Assert.*
import org.junit.Test

class WatchPageTest {
    @Test fun t02SwitchOnlyAfterHome() {
        val pages = Demo.states.map(::watchPage)
        assertEquals("建议折返", pages[3].title)
        assertFalse(pages.take(5).any { "安静" in it.primary })
        assertEquals("安静 60 秒", pages[5].primary)
        assertEquals("余 10 秒", pages.last().time)
    }
}
