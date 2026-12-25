package cn.songyixia.wear

import cn.songyixia.core.*
import java.util.Locale

data class WatchPage(val title: String, val time: String, val description: String, val primary: String, val secondary: String? = null)

private fun clock(seconds: Int) = String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)

/** Demo frames use their own timestamp. Live rest callers pass monotonic time in the same domain. */
fun watchPage(s: SessionState, nowMs: Long = s.lastMs): WatchPage {
    val d = decide(s, nowMs)
    val time = clock(d.remainingSec)
    return when (s.phase) {
        Phase.READY -> if (d.canWalk) WatchPage("课间散步", time, "已预留 2 分钟", "出发去中庭", "本轮不走了")
            else if (s.declinedWalk) WatchPage("本轮不走", time, "可以原地静休", "结束本轮")
            else WatchPage("留在原地", time, "暂不建议外出", if (d.remainingSec > 0) "原地静休" else "结束")
        Phase.OUTBOUND -> {
            val target = if (s.target == Point.COURT) "中庭" else "树荫口"
            if (d.recommendation == Recommendation.TIMER_ONLY) WatchPage("仅计时", time, "请自主返回", "返回")
            else WatchPage("去往$target", time, "停稳后再确认", "已到$target")
        }
        Phase.AT_POINT -> when (d.recommendation) {
            Recommendation.CAN_CONTINUE -> WatchPage("可以继续", time, "继续需 ${clock(d.continueSec!!)}", "排队 60 秒")
            Recommendation.RETURN_NOW -> WatchPage("建议折返", time, "直返约 ${clock(d.returnSec!!)}", "现在回去")
            Recommendation.INSUFFICIENT -> WatchPage("时间可能不足", time, "请自主返回", "返回")
            else -> WatchPage("仅计时", time, "位置或路线未确认", "返回")
        }
        Phase.RETURNING -> WatchPage("正在返回", time, "回座后再确认", "已回到座位")
        Phase.HOME -> WatchPage("已回座", time, if (d.restSec != null) "留 10 秒收尾" else "准备下一件事",
            d.restSec?.let { "安静 $it 秒" } ?: "结束")
        Phase.RESTING -> {
            // Show the rest itself, excluding any reserve. Round the display up only.
            val left = (minOf(s.deadlineMs, requireNotNull(s.restUntilMs)) - nowMs).coerceAtLeast(0)
            val due = d.recommendation == Recommendation.AWAIT_CONFIRMATION
            WatchPage(if (due) "静休到时" else "安静片刻", clock(((left + 999) / 1000).toInt()),
                if (due) "准备好再结束" else "放下手腕，歇一会儿",
                if (due) "确认结束" else "提前结束")
        }
        Phase.FINISHED -> if (s.segments.isEmpty()) WatchPage("本轮结束", time, "未开始休息", "回到首页")
            else WatchPage("休息结束", "余 ${d.remainingSec} 秒", "1 次休息 · ${s.segments.size} 段", "回到首页")
    }
}
