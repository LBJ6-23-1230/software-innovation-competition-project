package cn.songyixia.wear

import cn.songyixia.core.*

/**
 * One watch screen. [primary] and [secondary] are the suggested actions for the happy path;
 * the ViewModel turns them (plus any extra options) into real [Action] buttons.
 */
data class WatchPage(
    val title: String,
    val time: String,
    val description: String,
    val primary: String? = null,
    val secondary: String? = null
)

/**
 * Renders a [SessionState] at [nowMs] (wall-clock ms) as a watch page. Pure presentation:
 * the same state and instant always produce the same page.
 */
fun watchPage(s: SessionState, nowMs: Long = s.lastMs): WatchPage {
    val d = decide(s, nowMs)
    val time = "余 ${d.remainingSec} 秒"
    return when (s.phase) {
        Phase.READY -> if (s.declinedWalk)
            WatchPage("已拒绝本轮散步", time, "可以原地休息，或结束本轮", "结束本轮")
        else
            WatchPage("松一下", time, "课间 10 分钟 · 预留 2 分钟", "出发去中庭", "本轮不走了")
        Phase.OUTBOUND -> WatchPage("去往中庭", time, "到达后停稳再确认", "已到中庭")
        Phase.AT_POINT -> when (d.recommendation) {
            Recommendation.CAN_CONTINUE -> WatchPage("可以继续", time, "继续需 ${d.continueSec} 秒", "排队 60 秒")
            Recommendation.RETURN_NOW -> WatchPage("建议折返", time, "直返约 ${d.returnSec} 秒", "现在回去")
            // Unknown landmark: no continue, no rest offer — only a plain return remains.
            else -> WatchPage("停止扩展路线", time, "请自主返回", "返回")
        }
        Phase.RETURNING -> WatchPage("正在返回", time, "回座后再确认", "已回到座位")
        Phase.HOME -> WatchPage("已回座", time, "保留 10 秒操作时间", d.restSec?.let { "安静 $it 秒" } ?: "结束")
        Phase.RESTING -> WatchPage("静静坐一会儿", time, "需要时可以随时结束", "到时确认结束")
        Phase.FINISHED -> WatchPage("休息结束", time, "1 次休息 · ${s.segments.size} 段", "填写反馈", "再走一次")
    }
}
