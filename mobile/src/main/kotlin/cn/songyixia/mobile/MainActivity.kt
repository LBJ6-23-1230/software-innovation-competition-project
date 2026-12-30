package cn.songyixia.mobile

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.songyixia.core.*
import cn.songyixia.sync.*
import cn.songyixia.mobile.data.EventDatabase
import cn.songyixia.mobile.data.RoomStore
import cn.songyixia.mobile.data.ReviewDatabase
import cn.songyixia.mobile.data.ReviewRow
import cn.songyixia.mobile.data.ReviewStats
import cn.songyixia.mobile.data.reviewStats
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val scenario = assets.open("demo-01.json").bufferedReader().use { Scenario(it.readText()) }
        val store = RoomStore(EventDatabase.build(this), scenario)
        setContent { MobileApp(scenario, store) }
    }
}

private val pine = Color(0xFF123E38)
private val teal = Color(0xFF166355)
private val mint = Color(0xFFD9EFE6)
private val paper = Color(0xFFF5F7F3)
private val muted = Color(0xFF526D66)
private val clay = Color(0xFF99411D)
private val honey = Color(0xFFFFE6BF)
private val round = RoundedCornerShape(22.dp)
private val demoTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(ZoneOffset.ofHours(8))
private fun stamp(ms: Long): String {
    val instant = Instant.ofEpochMilli(ms)
    return if (instant.epochSecond % 60L == 0L) demoTime.format(instant)
        else demoTime.format(instant) + String.format(Locale.ROOT, ":%02d", instant.epochSecond % 60L)
}
private fun clock(seconds: Int) = String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
private fun span(seconds: Long): String = when {
    seconds < 60L -> "$seconds 秒"
    seconds % 60L == 0L -> "${seconds / 60L} 分钟"
    else -> "${seconds / 60L} 分 ${seconds % 60L} 秒"
}
private val tabs = listOf("今天", "路线", "回顾", "设置")
private val icons = listOf(Symbol.SUN, Symbol.PATH, Symbol.HISTORY, Symbol.SETTINGS)

@Composable
private fun Label(text: String, modifier: Modifier = Modifier, size: Int = 15,
                  color: Color = pine, bold: Boolean = false) {
    BasicText(text, modifier, style = TextStyle(fontSize = size.sp, color = color,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontFeatureSettings = "tnum",
        lineHeight = (size * if (size > 32) 1.13f else 1.4f).sp))
}

@Composable
private fun Command(text: String, primary: Boolean = false, warn: Boolean = false, action: () -> Unit) {
    val bg = when { warn -> Color(0xFFFFEADB); primary -> pine; else -> mint }
    val ink = when { warn -> clay; primary -> Color.White; else -> pine }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(bg)
        .clickable(role = Role.Button, onClick = action).heightIn(min = 52.dp).padding(14.dp, 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Label(text, size = 16, color = ink, bold = true)
        if (primary) {
            Spacer(Modifier.width(9.dp))
            Icon(Symbol.NEXT, mint, 19)
        }
    }
}

@Composable
private fun Panel(tint: Color = Color.White, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(tint, round).padding(19.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun Navigation(tab: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().selectableGroup()
        .padding(horizontal = 10.dp, vertical = 6.dp)) {
        tabs.forEachIndexed { i, name ->
            val active = tab == i
            val color = if (active) pine else muted
            Column(Modifier.weight(1f).clip(round).selectable(active, role = Role.Tab) { select(i) }
                .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(Modifier.size(58.dp, 31.dp).background(if (active) mint else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center) { Icon(icons[i], color) }
                Label(name, size = 12, color = color, bold = active)
            }
        }
    }
}

@Composable
private fun MobileApp(scenario: Scenario, store: RoomStore) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current.applicationContext
    val reviewDao = remember(context) { ReviewDatabase.get(context).reviews() }
    val rows by reviewDao.active().collectAsState(initial = emptyList())
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val stats = remember(rows, today, zone) { reviewStats(rows, today, zone) }
    val latestMs = rows.maxOfOrNull { it.receivedMs }
    val replay = remember(store) { Replay(scenario, store) }
    val scope = rememberCoroutineScope()
    var sample by remember { mutableStateOf(Snapshot(0, Demo.start, null, false)) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var lastTap by remember { mutableLongStateOf(-1000L) }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeId by remember { mutableIntStateOf(0) }
    LaunchedEffect(noticeId, tab) {
        if (tab == 0 && notice != null) delay(4200)
        notice = null
    }
    fun show(announce: Boolean = false, block: suspend () -> Snapshot) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val previous = sample.count
                sample = block()
                if (announce && tab == 0) {
                    notice = sample.importNotice(previous, scenario.stream.size)
                    noticeId++
                } else notice = null
                failed = false
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                notice = null
                failed = true
            } finally {
                busy = false
                loading = false
            }
        }
    }
    LaunchedEffect(replay) { show { replay.current() } }
    fun reset() = show { replay.reset().also { tab = 0 } }
    BackHandler(enabled = tab != 0) { tab = 0 }
    Column(Modifier.fillMaxSize().background(paper).statusBarsPadding()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(20.dp, 15.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val narrow = LocalWindowInfo.current.containerSize.width <
                    with(LocalDensity.current) { 300.dp.toPx() * fontScale }
                Image(painterResource(R.drawable.brand), null, Modifier.size(33.dp))
                Spacer(Modifier.width(9.dp))
                Label(if (tab == 0) stringResource(R.string.app_name) else tabs[tab], size = if (narrow) 20 else 23, bold = true)
                Spacer(Modifier.weight(1f))
                Icon(Symbol.WATCH, muted, 18)
                Spacer(Modifier.width(5.dp))
                Label(if (tab == 2) "手表与示例" else "本地演示", size = 12, color = muted)
            }
            key(tab) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 3.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    if (loading || failed) {
                        Panel {
                            Label(if (failed) "无法读取本地记录，请检查可用空间" else "正在打开本地记录…")
                            if (failed) Command("重新读取") { show { replay.current() } }
                        }
                        return@Column
                    }
                    val n = sample.count
                    when (tab) {
                        0 -> if (sample.deleted) {
                            Panel {
                                Label("本次示例已删除", size = 20, bold = true)
                                Label("旧事件不会恢复这条记录。可以重新开始一轮演示。", color = muted)
                                Command("重开演示", true) { reset() }
                            }
                        } else {
                            TodaySummary(stats, latestMs) { tab = 2 }
                            Label("课间演示 · 合成数据", size = 13, color = muted)
                            Today(sample, scenario.stream.size, advance = {
                                val time = SystemClock.elapsedRealtime()
                                if (sample.count == n && time - lastTap >= 350) {
                                    lastTap = time
                                    show { replay.next() }
                                }
                            }, full = { show(announce = true) { replay.load() } }, review = { tab = 2 },
                                routes = { tab = 1 }, reset = { reset() })
                        }
                        1 -> Routes(scenario.frame(2))
                        2 -> {
                            WeekSummary(stats)
                            WatchHistory(rows)
                            Label("课间演示 · 合成数据", size = 13, color = muted)
                            Review(sample, { tab = 0 }, { show { replay.redeliverHome() } })
                        }
                        3 -> Settings(sample, { show { replay.delete() } }, { show { replay.load() } }, { reset() })
                    }
                    if (tab >= 2) sample.lastAck?.let { ack ->
                        val hint = when (ack.status) {
                            Status.COMMITTED -> "已合并，重复事件只记一次"
                            Status.DISCARDED -> "已丢弃"
                            Status.GAP -> "等待前序事件"
                            Status.CONFLICT -> "存在冲突"
                            Status.OFFLINE -> "已断开"
                        }
                        Label("本地回执  ${ack.eventId}  ·  $hint", size = 13, color = muted)
                    }
                }
            }
        }
        if (tab == 0) notice?.let { message ->
            Label(message, Modifier.widthIn(max = 600.dp).fillMaxWidth().background(pine)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(16.dp, 12.dp),
                size = 14, color = Color.White, bold = true)
        }
        Navigation(tab) { tab = it }
    }
}

@Composable
private fun TodaySummary(stats: ReviewStats, latestMs: Long?, onReview: () -> Unit) {
    val today = stats.today
    val format = remember { DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZoneId.systemDefault()) }
    Panel {
        if (today.count == 0) {
            Label("暂无手表记录", size = 20, bold = true)
            Label("在手表完成课间计时后，选择「发送到手机」，即可在此查看今日次数与时长。", color = muted)
            Label("未收到记录时，不据此推断手表当前是否连接。", size = 13, color = muted)
        } else {
            Label("今日来自手表", size = 14, color = muted)
            Label("${today.count} 次", size = 40, color = pine, bold = true)
            Label("合计 ${span(today.totalSec)}", size = 16, bold = true)
            latestMs?.let { Label("最近接收 ${format.format(Instant.ofEpochMilli(it))}", size = 13, color = muted) }
            TextAction("查看近 7 日回顾") { onReview() }
        }
    }
}

@Composable
private fun WeekSummary(stats: ReviewStats) {
    val totalCount = stats.last7Days.sumOf { it.count }
    val totalSec = stats.last7Days.sumOf { it.totalSec }
    val todayDate = stats.today.date
    Panel {
        Label("近 7 日", size = 19, bold = true)
        if (totalCount == 0) {
            Label("暂无手表记录", color = muted)
        } else {
            Label("共 $totalCount 次 · ${span(totalSec)}", size = 15, bold = true)
            stats.last7Days.forEach { day ->
                val name = when (day.date) {
                    todayDate -> "今天"
                    todayDate.minusDays(1) -> "昨天"
                    else -> DateTimeFormatter.ofPattern("M/d", Locale.ROOT).format(day.date)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(name, Modifier.weight(1f), 14, muted)
                    if (day.count == 0) Label("—", size = 14, color = muted)
                    else Label("${day.count} 次 · ${span(day.totalSec)}", size = 14, color = teal, bold = true)
                }
            }
        }
    }
}

@Composable
private fun Today(sample: Snapshot, total: Int, advance: () -> Unit, full: () -> Unit, review: () -> Unit,
                  routes: () -> Unit, reset: () -> Unit) {
    val s = sample.state
    val d = sample.decision
    val finished = s.phase == Phase.FINISHED
    val returning = d.recommendation == Recommendation.RETURN_NOW
    val remaining = s.restUntilMs?.let { BudgetPolicy.left(it, s.lastMs) } ?: d.remainingSec
    val caption = when (s.phase) {
        Phase.READY -> "课间可用时间"
        Phase.RESTING -> "静休剩余时间"
        Phase.FINISHED -> "结束时的余量"
        else -> "课间剩余时间"
    }
    Box(Modifier.fillMaxWidth().clip(round)) {
        Daylight(Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().heightIn(min = 226.dp).padding(start = 21.dp, top = 20.dp, bottom = 92.dp)) {
            Label(caption, size = 14, color = pine, bold = true)
            Label(clock(remaining), size = if (LocalDensity.current.fontScale > 1.2f) 38 else 49, color = pine, bold = true)
            Label("${stamp(s.startMs)} 开始  ·  ${stamp(s.deadlineMs)} 截止", size = 13, color = pine)
        }
    }
    val (title, hint, next) = when (s.phase) {
        Phase.READY -> Triple("去中庭走走", "课间 10 分钟，留 2 分钟准备上课。", "出发去中庭")
        Phase.OUTBOUND -> Triple("去往中庭", "到达地标后，停稳再确认。", "已到中庭")
        Phase.AT_POINT -> if (returning)
            Triple("现在折返", "排队后，直返约 ${clock(d.returnSec!!)}，预计回座还剩 ${d.remainingSec - d.returnSec!!} 秒。", "现在回去")
        else Triple("还能走一段", "经树荫口再返回约需 ${clock(d.continueSec!!)}。试试排队后还有多少时间。", "模拟排队 60 秒")
        Phase.RETURNING -> Triple("正在返回", "到座位后再确认，按实际余量决定能歇多久。", "已回到座位")
        Phase.HOME -> Triple("已回座", "留 10 秒收尾，还能安静坐 ${d.restSec} 秒。", "静休 ${d.restSec} 秒")
        Phase.RESTING -> Triple("安静片刻", "这段静休已扣除收尾时间，和散步共用一次课间。", "模拟到时并结束")
        Phase.FINISHED -> Triple("休息结束", "这次散步和静休合计 ${clock(((s.lastMs - s.startMs) / 1000).toInt())}，记为一次。", "查看回顾")
    }
    Panel(if (returning) Color(0xFFFFF3E4) else Color.White) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(title, Modifier.weight(1f), 21, if (returning) clay else pine, true)
            Label("演示  ${sample.count} / $total", size = 13, color = muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(total) {
                Box(Modifier.weight(1f).height(4.dp).background(
                    if (it < sample.count) { if (returning) clay else teal } else Color(0xFFDCE8E2), CircleShape))
            }
        }
        Label(hint, color = muted)
        Command(next, true, action = if (finished) review else advance)
    }
    Row(Modifier.fillMaxWidth().clip(round).background(mint).clickable(role = Role.Button, onClick = routes)
        .padding(18.dp, 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Symbol.PATH, teal, 26)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Label("自习区  →  中庭  →  自习区", size = 15, bold = true)
            Label("查看路线 · 试算排队时间", size = 13, color = muted)
        }
        Icon(Symbol.NEXT, teal, 18)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        if (sample.count > 0) TextAction("重开演示", reset)
        TextAction(if (finished) "重复导入检查去重" else "一键回放完整课间", full)
    }
}

@Composable
private fun TextAction(label: String, click: () -> Unit) {
    Box(Modifier.clip(round).clickable(role = Role.Button, onClick = click).heightIn(min = 48.dp)
        .padding(8.dp), contentAlignment = Alignment.Center) { Label(label, size = 14, color = teal, bold = true) }
}

@Composable
private fun Routes(court: SessionState) {
    val r = requireNotNull(court.route)
    var wait by rememberSaveable { mutableIntStateOf(60) }
    val d = decide(court, court.lastMs + wait * 1000L)
    val canContinue = d.recommendation == Recommendation.CAN_CONTINUE
    val short = d.recommendation == Recommendation.INSUFFICIENT
    Panel {
        Label("中庭短线", size = 22, bold = true)
        Label("合成路线 · 仅供试算", size = 13, color = muted)
        listOf("自习区 → 中庭" to r.outboundSec, "中庭 → 自习区" to r.returnSec,
            "中庭 → 树荫口" to r.nextSec, "树荫口 → 自习区" to r.farReturnSec).forEach { (leg, seconds) ->
            if (seconds != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(if (leg.endsWith("自习区")) Color(0xFFE6AD58) else teal, CircleShape))
                Spacer(Modifier.width(10.dp))
                Label(leg, modifier = Modifier.weight(1f))
                Label(clock(seconds), size = 16, color = teal, bold = true)
            }
        }
    }
    Panel(if (canContinue) mint else Color(0xFFFFF3E4)) {
        Label("在中庭等多久？", size = 19, bold = true)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0, 20, 60, 140).forEach { seconds ->
                val active = seconds == wait
                Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .background(if (active) pine else Color.White)
                    .selectable(active, role = Role.RadioButton) { wait = seconds }
                    .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    Label(if (seconds == 0) "不等" else "$seconds 秒", size = 13, color = if (active) Color.White else pine, bold = active)
                }
            }
        }
        Label(when {
            canContinue -> "可以继续"
            short -> "返程时间可能不足"
            else -> "建议折返"
        }, size = 22, color = if (canContinue) pine else clay, bold = true)
        Label("剩余 ${clock(d.remainingSec)}，经过树荫口需 ${clock(d.continueSec!!)}，直返约 ${clock(d.returnSec!!)}。")
        Label(when {
            short -> "直返时间已超过余量，请自主安排返回。"
            canContinue -> "继续走，预计还能留出 ${d.remainingSec - d.continueSec!!} 秒。"
            else -> "余量不足以多走一段并留出缓冲。现在直返预计余 ${d.remainingSec - d.returnSec!!} 秒。"
        }, size = 14, color = muted)
    }
    Label("使用课间示例的截止时间。试算不会改变今天的回放。", size = 13, color = muted)
}

@Composable
private fun WatchHistory(rows: List<ReviewRow>) {
    val context = LocalContext.current.applicationContext
    val dao = remember(context) { ReviewDatabase.get(context).reviews() }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    Panel {
        Label("来自手表 · ${rows.size} 次", size = 19, bold = true)
        if (rows.isEmpty()) Label("在手表完成课间计时后，选择「发送到手机」即可在此回顾。", color = muted)
        val format = remember { DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(java.time.ZoneId.systemDefault()) }
        for (row in if (expanded) rows else rows.take(3)) key(row.id) {
            val end = when (row.outcome) {
                "CONFIRMED" -> "已完成"
                "TIMEOUT" -> "已超时"
                else -> "提前结束"
            }
            Label("${format.format(Instant.ofEpochMilli(row.receivedMs))} 收到 · $end", color = muted, size = 13)
            Label("散步 ${clock(row.walkSec)}   静休 ${clock(row.quietSec)}", bold = true)
            if (confirm == row.id) {
                Label("删除后，重发同一条记录也无法恢复。", color = clay)
                Command("确认删除", warn = true) {
                    scope.launch {
                        try {
                            dao.delete(row.id)
                            failed = false
                            confirm = null
                        } catch (e: android.database.SQLException) {
                            failed = true
                        }
                    }
                }
                TextAction("取消") { confirm = null }
            } else TextAction("删除这条记录") { confirm = row.id }
        }
        if (failed) Label("删除失败，请重试", color = clay)
        if (rows.size > 3) TextAction(if (expanded) "收起" else "查看全部") { expanded = !expanded }
    }
}

@Composable
private fun Review(sample: Snapshot, goToday: () -> Unit, redeliver: () -> Unit) {
    val state = sample.state
    if (sample.count == 0) {
        Panel {
            Label(if (sample.deleted) "记录已删除" else "还没有休息记录", size = 20, bold = true)
            Label("从「今天」体验一次课间，回到这里看散步和静休的用时。", color = muted)
            Command("回到今天", true, action = goToday)
        }
        return
    }
    val finished = state.phase == Phase.FINISHED
    val elapsed = ((state.lastMs - state.startMs) / 1000).toInt()
    Panel(pine) {
        Label(if (finished) "课间休息 · 已结束" else "课间休息 · 演示中", size = 15, color = mint)
        Label(clock(elapsed), size = 42, color = Color.White, bold = true)
        Label("1 次休息  ·  ${state.segments.size} 段活动  ·  ${sample.count} 条事件", size = 14, color = Color.White)
        if (elapsed > 0) Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)) {
            state.segments.forEach { segment ->
                val time = (segment.endMs ?: state.lastMs) - segment.startMs
                if (time > 0) Box(Modifier.weight(time.toFloat()).fillMaxHeight()
                    .background(if (segment.activity == Activity.WALK) mint else honey))
            }
        }
    }
    Panel {
        Label("这一趟", size = 19, bold = true)
        state.segments.forEach { segment ->
            val walk = segment.activity == Activity.WALK
            val end = segment.endMs
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(if (walk) mint else honey, CircleShape),
                    contentAlignment = Alignment.Center) { Icon(if (walk) Symbol.PATH else Symbol.SUN, pine) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Label(if (walk) "散步" else "原地静休", size = 16, bold = true)
                    Label(if (walk && state.version >= 3) "含排队 60 秒" else "${stamp(segment.startMs)} 开始", size = 13, color = muted)
                }
                Label(if (end == null) "进行中" else clock(((end - segment.startMs) / 1000).toInt()), size = 17, color = teal, bold = true)
            }
        }
        if (finished) {
            val backMs = state.segments.first().endMs ?: state.lastMs
            val atHome = BudgetPolicy.left(state.deadlineMs, backMs)
            Label("回座余 $atHome 秒，结束时余 ${sample.decision.remainingSec} 秒。", size = 14, color = muted)
        }
    }
    if (state.atOrigin) Command("重发回座事件", action = redeliver)
    if (!finished) Command("继续课间演示", true, action = goToday)
}

@Composable
private fun Settings(sample: Snapshot, delete: () -> Unit, load: () -> Unit, reset: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Panel {
        Label("手表与手机", size = 20, bold = true)
        Label("在已配对的手表上完成课间计时后，可主动发送本次时长和结束状态。下方操作只影响合成示例。独立静休和反馈留在手表端。", color = muted)
    }
    Panel {
        Label("演示数据", size = 20, bold = true)
        Label("只使用合成路线和事件。进度保存在本机，关闭后仍可继续。重开演示会重置这次记录。", size = 14, color = muted)
        if (sample.deleted) Label("已删除，重放旧事件也不会恢复记录。", color = clay)
        if (confirm) {
            Label("确定删除本轮合成记录？", bold = true)
            Command("确认删除", warn = true) { confirm = false; delete() }
            Command("取消") { confirm = false }
        } else {
            Command("重开演示", action = reset)
            Command("模拟重放旧事件", action = load)
            if (!sample.deleted && sample.count > 0) Command("删除本轮记录", warn = true) { confirm = true }
        }
    }
    Label("当前没有读取定位、心率或麦克风。", size = 13, color = muted)
}
