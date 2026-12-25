package cn.songyixia.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.songyixia.core.*
import cn.songyixia.mobile.data.EventDatabase
import cn.songyixia.mobile.data.RoomStore
import cn.songyixia.sync.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scenario = assets.open("demo-01.json").bufferedReader().use { Scenario(it.readText()) }
        val store = RoomStore(EventDatabase.build(this), Demo.start)
        setContent { MobileApp(scenario, store) }
    }
}

private val green = Color(0xFF104C40)
private val lime = Color(0xFFD5F6AC)
private val muted = Color(0xFF4B665F)

@Composable
private fun Label(text: String, size: Int = 15, color: Color = green, bold: Boolean = false) =
    BasicText(text, style = TextStyle(fontSize = size.sp, color = color, lineHeight = (size * 1.45f).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))

@Composable
private fun Command(name: String, primary: Boolean = false, action: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(if (primary) green else Color.White)
        .clickable(role = Role.Button, onClick = action).padding(15.dp), contentAlignment = Alignment.Center) {
        Label(name, 16, if (primary) Color.White else green, true)
    }
}

@Composable
private fun MobileApp(scenario: Scenario, store: RoomStore) {
    val replay = remember(scenario) { Replay(scenario, store) }
    val scope = rememberCoroutineScope()
    var sample by remember { mutableStateOf(Snapshot(0, Demo.start, null, false)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { sample = replay.current() }

    val state = sample.state
    val steps = listOf("准备出发", "正在去中庭", "还可以走一段", "排队后建议折返",
        "正在返回", "已回座", "安静休息中", "休息结束")
    Column(Modifier.fillMaxSize().background(Color(0xFFF4F7F1)).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Label("松一下", 30, bold = true)
        Label("开发预览   /   本地合成数据   /   已持久化", 13, muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("今天", "路线", "回顾", "设置").forEachIndexed { n, title ->
                Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (tab == n) lime else Color.White)
                    .clickable(role = Role.Tab) { tab = n }.padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center) { Label(title, 15, bold = tab == n) }
            }
        }
        when (tab) {
            0 -> {
                Column(Modifier.fillMaxWidth().background(green, RoundedCornerShape(22.dp)).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label(if (sample.deleted) "本次记录已删除" else steps[sample.count], 19, Color.White, true)
                    if (!sample.deleted) {
                        Label("剩余 ${sample.decision.remainingSec} 秒", 32, lime, true)
                        Label("10:20 开始   ·   10:28 截止", 14, Color.White)
                        sample.decision.returnSec?.let { Label("直返约 $it 秒", 15, Color.White) }
                        sample.decision.restSec?.let { Label("可接续 $it 秒静休", 15, Color.White) }
                    }
                }
                if (!sample.deleted && sample.count < scenario.stream.size)
                    Command("推进下一步   ${sample.count} / 7", true) { scope.launch { sample = replay.next() } }
                Command(if (sample.count == 7) "重复导入，检查去重" else "回放完整课间样例") {
                    scope.launch { sample = replay.load() }
                }
                Command("重开本地演示") { scope.launch { sample = replay.reset() } }
                Label("按钮推进合成时间，切换到回顾查看活动段。", 14, muted)
            }
            1 -> {
                Label("自习区 → 中庭 → 树荫口", 21, bold = true)
                val route = requireNotNull(scenario.frame(0).route)
                Label("自习区到中庭　${route.outboundSec} 秒\n中庭直返　${route.returnSec} 秒\n中庭到树荫口　${route.nextSec} 秒\n树荫口直返　${route.farReturnSec} 秒")
                Label("仅供联调。现场核验前不提供实际出行建议。", 14, muted)
            }
            2 -> {
                Label("已合并 ${sample.count} 条事件", 20, bold = true)
                if (sample.count == 0) Label("尚无记录，请在今天页推进样例。", color = muted)
                else {
                    Label("1 次休息  ·  ${state.segments.size} 段  ·  未评价")
                    state.segments.forEachIndexed { i, segment ->
                        val duration = segment.endMs?.let { "${(it - segment.startMs) / 1000} 秒" } ?: "进行中"
                        val title = if (segment.activity == Activity.WALK) "散步（含等候）" else "静休"
                        Label("${i + 1}   $title   $duration")
                    }
                }
                Command("重发 e05，检查回执") { scope.launch { sample = replay.redeliverHome() } }
            }
            3 -> {
                Label("本地调试", 20, bold = true)
                Label("事件已写入本地数据库。删除后重发原事件会被丢弃。重开演示将清空测试库。")
                Command("删除本次合成记录") { scope.launch { sample = replay.delete() } }
                Command("模拟重放旧事件") { scope.launch { sample = replay.load() } }
                Command("重开本地演示") { scope.launch { sample = replay.reset() } }
            }
        }
        sample.lastAck?.let { ack ->
            val hint = when (ack.status) {
                Status.COMMITTED -> "已合并"
                Status.DISCARDED -> "已丢弃"
                Status.GAP -> "待补齐前序"
                Status.CONFLICT -> "冲突"
                Status.OFFLINE -> "已断开"
            }
            Label("模拟回执   ${ack.eventId}   ·   $hint", 14, muted)
        }
    }
}
