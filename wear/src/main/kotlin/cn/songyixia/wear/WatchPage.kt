package cn.songyixia.wear

import cn.songyixia.core.*

data class WatchPage(val title: String, val time: String, val description: String, val primary: String)

/** Presentation of the seven-event rehearsal. Time moves only when the user taps. */
fun watchPage(s: SessionState): WatchPage {
    val d = decide(s, s.lastMs)
    val time = "余 ${d.remainingSec} 秒"
    return when (s.phase) {
        Phase.READY -> WatchPage("松一下", time, "课间 10 分钟 · 预留 2 分钟", "出发去中庭")
        Phase.OUTBOUND -> WatchPage("去往中庭", time, "到达后停稳再确认", "已到中庭")
        Phase.AT_POINT -> when (d.recommendation) {
            Recommendation.CAN_CONTINUE -> WatchPage("可以继续", time, "继续需 ${d.continueSec} 秒", "排队 60 秒")
            Recommendation.RETURN_NOW -> WatchPage("建议折返", time, "直返约 ${d.returnSec} 秒", "现在回去")
            else -> WatchPage("停止扩展路线", time, "请自主返回", "返回")
        }
        Phase.RETURNING -> WatchPage("正在返回", time, "回座后再确认", "已回到座位")
        Phase.HOME -> WatchPage("已回座", time, "保留 10 秒操作时间", d.restSec?.let { "安静 $it 秒" } ?: "结束")
        Phase.RESTING -> WatchPage("静静坐一会儿", time, "需要时可以随时结束", "到时确认结束")
        Phase.FINISHED -> WatchPage("休息结束", time, "1 次休息 · ${s.segments.size} 段", "再走一次")
    }
}
