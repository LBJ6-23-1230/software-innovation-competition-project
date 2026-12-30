package cn.songyixia.wear

import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.songyixia.core.*
import cn.songyixia.sync.Scenario
import cn.songyixia.sync.WearTransport
import cn.songyixia.sync.Status
import cn.songyixia.sync.BreakSummary
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scenario = assets.open("demo-01.json").bufferedReader().use { Scenario(it.readText()) }
        setContent { WatchApp(scenario) }
    }
}

private val night = Color(0xFF051715)
private val mint = Color(0xFFAAEBD1)
private val sun = Color(0xFFFFCA77)
private val mist = Color(0xFFB6D4CC)
private val panel = Color(0xFF1B3733)

@Composable
private fun Line(label: String, size: Int, color: Color = Color.White, bold: Boolean = false) {
    BasicText(label, style = TextStyle(fontSize = size.sp, color = color, textAlign = TextAlign.Center,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, fontFeatureSettings = "tnum"))
}

@Composable
private fun Pill(label: String, color: Color = mint, onTap: () -> Unit) {
    Box(Modifier.fillMaxWidth(if (compact()) .80f else .89f).heightIn(min = 48.dp).clip(CircleShape).background(color)
        .clickable(role = Role.Button, onClick = onTap).padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center) {
        Line(label, if (compact()) 14 else 15, if (color == panel) Color.White else night, true)
    }
}

@Composable
private fun Orbit(progress: Float, accent: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val radius = size.minDimension / 2f - 6.dp.toPx()
        val origin = center - Offset(radius, radius)
        val bounds = Size(radius * 2, radius * 2)
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        val arc = progress.coerceIn(0f, 1f) * 324f
        drawArc(panel, 108f, 324f, false, origin, bounds, style = stroke)
        drawArc(accent, 108f, arc, false, origin, bounds, style = stroke)
        val angle = Math.toRadians((108f + arc).toDouble())
        val point = center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * radius
        drawCircle(night, 6.dp.toPx(), point)
        drawCircle(sun, 4.dp.toPx(), point)
    }
}

@Composable
private fun compact() = LocalConfiguration.current.screenHeightDp <= 202 || LocalDensity.current.fontScale > 1.15f

@Composable
private fun Face(key: Any, content: @Composable ColumnScope.() -> Unit) {
    key(key) {
        Column(Modifier.fillMaxWidth(if (compact()) .78f else .72f).verticalScroll(rememberScrollState())
            .padding(vertical = if (compact()) 10.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (compact()) 2.dp else 4.dp),
            content = content)
    }
}

private enum class Screen { HOME, LENGTH, LIVE, DEMO, WALK, INTRO, PENDING }

@Composable
fun WatchApp(scenario: Scenario) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var duration by rememberSaveable { mutableIntStateOf(60) }
    var totalSec by rememberSaveable { mutableIntStateOf(600) }
    var reserveSec by rememberSaveable { mutableIntStateOf(120) }
    var started by rememberSaveable { mutableLongStateOf(0L) }
    val resolver = LocalContext.current.contentResolver
    val boot = remember { Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1) }
    val context = LocalContext.current.applicationContext
    val vm = remember {
        WatchViewModel(System::currentTimeMillis, SystemClock::elapsedRealtime,
            { if (boot < 0) "" else boot.toString() }, PrefsWatchStore(context), PrefsPendingSummaryStore(context))
    }
    var screen by rememberSaveable {
        mutableStateOf(if (vm.shouldResumeTimer) Screen.WALK else Screen.HOME)
    }
    LaunchedEffect(vm) {
        if (screen == Screen.WALK && !vm.hasSession) screen = Screen.HOME
    }
    var sessionBoot by rememberSaveable { mutableIntStateOf(-1) }
    var lastTap by remember { mutableLongStateOf(-1000L) }
    fun once(action: () -> Unit) {
        val time = SystemClock.elapsedRealtime()
        if (time - lastTap < 350) return
        lastTap = time
        action()
    }
    fun home() { screen = Screen.HOME }
    BackHandler(enabled = screen in listOf(Screen.DEMO, Screen.LENGTH, Screen.INTRO, Screen.WALK)) { home() }
    Box(Modifier.fillMaxSize().background(night), contentAlignment = Alignment.Center) {
        when (screen) {
            Screen.HOME -> Face(screen) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Image(painterResource(R.drawable.brand), null, Modifier.size(24.dp))
                    Line(stringResource(R.string.app_name), 16, Color.White, true)
                }
                if (!vm.hasSession || vm.state?.phase == Phase.FINISHED) {
                    Pill("原地静休") { once { screen = Screen.LENGTH } }
                }
                if (vm.hasSession) {
                    Pill(if (vm.state?.phase == Phase.FINISHED) "查看本轮" else "继续本轮") {
                        once { screen = Screen.WALK }
                    }
                } else {
                    Pill("课间计时", panel) { once { screen = Screen.INTRO } }
                }
                Pill("课间演示", panel) { once { index = 0; screen = Screen.DEMO } }
                if (vm.pendingSummaryCount > 0) {
                    Pill("待发 ${vm.pendingSummaryCount} 条", panel) { once { screen = Screen.PENDING } }
                }
            }
            Screen.INTRO -> Face(screen) {
                Line("课间多久", 15, mint, true)
                Line("总空档", 10, mist)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Choice("5分", totalSec == 300) { totalSec = 300 }
                    Choice("10分", totalSec == 600) { totalSec = 600 }
                    Choice("15分", totalSec == 900) { totalSec = 900 }
                }
                Line("预留", 10, mist)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Choice("0分", reserveSec == 0) { reserveSec = 0 }
                    Choice("1分", reserveSec == 60) { reserveSec = 60 }
                    Choice("2分", reserveSec == 120) { reserveSec = 120 }
                }
                Line("净计时 ${(totalSec - reserveSec) / 60} 分钟 · 示例路线", 12, mint, true)
                Pill("开始计时") { once { vm.startPlanned(BreakPlan(totalSec, reserveSec)); screen = Screen.WALK } }
                Pill("返回", panel) { home() }
            }
            Screen.WALK -> if (vm.hasSession) TimedBreak(vm, ::once, ::home)
            Screen.LENGTH -> Face(screen) {
                Line("静休多久", 17, bold = true)
                Line("静默计时 · 无提醒", 11, mist)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    val lengths = listOf(20, 60, 180)
                    for ((i, seconds) in lengths.withIndex()) {
                        val label = listOf("20秒", "1分", "3分")[i]
                        val active = seconds == duration
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                            .background(if (active) panel else night)
                            .semantics { contentDescription = if (active) "$label，已选" else label }
                            .clickable(role = Role.RadioButton) { duration = seconds },
                            contentAlignment = Alignment.Center) {
                            Line(label, 13, if (active) sun else mist, true)
                        }
                    }
                }
                Pill("开始静休") { once {
                    started = SystemClock.elapsedRealtime()
                    sessionBoot = boot
                    screen = Screen.LIVE
                } }
            }
            Screen.LIVE -> if (sessionBoot != boot || started > SystemClock.elapsedRealtime()) {
                Face(screen) {
                    Line("计时已失效", 17, sun)
                    Line("请重新选择时长", 13, mist)
                    Pill("回到首页") { home() }
                }
            } else LiveRest(started, duration) { once { home() } }
            Screen.PENDING -> PendingList(vm, ::once, ::home)
            Screen.DEMO -> {
                val frame = scenario.frame(index)
                val page = watchPage(frame)
                val end = frame.restUntilMs ?: frame.deadlineMs
                val total = end - (if (frame.phase == Phase.RESTING) frame.segments.last().startMs else frame.startMs)
                val accent = if (decide(frame, frame.lastMs).recommendation in
                    listOf(Recommendation.RETURN_NOW, Recommendation.INSUFFICIENT)) sun else mint
                Orbit((end - frame.lastMs).toFloat() / total, accent)
                Face(index) {
                    if (compact()) {
                        Line("演示 · ${page.title}", 12, accent, true)
                    } else {
                        Line("演示  $index / ${scenario.stream.size}", 11, mist)
                        Line(page.title, 17, accent, true)
                    }
                    Line(page.time, when {
                        frame.phase == Phase.FINISHED -> 22
                        compact() -> 27
                        else -> 34
                    }, Color.White, true)
                    Line(page.description, if (compact()) 11 else 12, mist)
                    val shown = index
                    Pill(if (frame.phase == Phase.RESTING) "模拟到时" else page.primary, accent) {
                        once {
                            if (index == shown) {
                                if (shown == scenario.stream.size) home() else index = shown + 1
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveRest(started: Long, duration: Int, leave: () -> Unit) {
    // No wall time, sensor data, history or transport. Time resumes from the elapsed clock after sleep.
    val rest = remember(started, duration) {
        val initial = SessionState("local-rest", Scene.STUDY, started,
            BudgetPolicy.net(started, duration), canLeave = false)
        reduce(initial, Action.StartRest(duration), started).state
    }
    var now by remember(started) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(started) {
        while (now < rest.deadlineMs) {
            withFrameMillis { now = SystemClock.elapsedRealtime() }
            delay(200)
        }
    }
    val page = watchPage(rest, now)
    val due = now >= rest.deadlineMs
    val accent = if (due) sun else mint
    Orbit(if (due) 1f else (rest.deadlineMs - now).toFloat() / (duration * 1000), accent)
    Face(due) {
        Line(page.title, if (compact()) 15 else 17, accent, true)
        Line(page.time, if (compact()) 28 else 36, Color.White, true)
        Line(page.description, if (compact()) 11 else 12, mist)
        Spacer(Modifier.height(2.dp))
        Pill(page.primary, if (due) sun else panel, leave)
    }
}

@Composable
private fun TimedBreak(vm: WatchViewModel, once: (() -> Unit) -> Unit, home: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(vm.nowMs) }
    var revision by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var receipt by remember { mutableStateOf<Status?>(null) }
    var clear by remember { mutableStateOf(false) }
    val state = vm.state ?: return
    val finished = state.phase == Phase.FINISHED
    LaunchedEffect(finished) {
        while (!finished) {
            withFrameMillis { now = vm.nowMs }
            delay(250)
        }
    }
    val time = now.coerceAtLeast(state.lastMs)
    val page = watchPage(state, time)
    val accent = if (decide(state, time).recommendation in listOf(Recommendation.INSUFFICIENT,
        Recommendation.RETURN_NOW, Recommendation.AWAIT_CONFIRMATION)) sun else mint
    val end = state.restUntilMs ?: state.deadlineMs
    val start = if (state.restUntilMs != null) state.segments.last().startMs else state.startMs
    if (!finished || !compact()) {
        Orbit(if (finished) 1f else (end - time).toFloat() / (end - start).coerceAtLeast(1L), accent)
    }
    fun tap(action: () -> Unit) = once {
        action()
        now = vm.nowMs
        revision++
    }
    BackHandler(enabled = clear || vm.screen == WatchViewModel.Screen.FEEDBACK) {
        clear = false
        vm.cancelFeedback()
        revision++
    }
    Face(revision) {
        when {
            clear -> {
                Line("清除本轮？", 16, sun, true)
                Line("手表记录和反馈将被清除，手机副本需单独删除。", 12, mist)
                Pill("清除并返回", sun) { tap { vm.reset(); home() } }
                Pill("取消", panel) { clear = false }
            }
            vm.screen == WatchViewModel.Screen.FEEDBACK -> {
                Line(if (vm.feedbackQuestion == 1) "这次更轻松吗？" else "还愿意再来吗？", 15, mint, true)
                Line("仅保存在手表", 11, mist)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    RoundAction("是", mint) { tap { vm.answerFeedback(true) } }
                    RoundAction("没有", panel) { tap { vm.answerFeedback(false) } }
                }
                Pill("跳过", panel) { tap { vm.answerFeedback(null) } }
            }
            finished -> {
                val summary = remember(state) { runCatching { BreakSummary.from(state) }.getOrNull() }
                Line(page.title, if (compact()) 14 else 16, mint, true)
                if (summary != null) {
                    Line("散步 ${summary.walkSec} 秒 · 静休 ${summary.quietSec} 秒", 12)
                    Line(when {
                        sending -> "正在发送…"
                        receipt == Status.COMMITTED -> "手机已保存"
                        receipt == Status.DISCARDED -> "手机已删除此记录"
                        receipt == Status.CONFLICT -> "记录冲突，未覆盖"
                        receipt == Status.OFFLINE -> "未获回执，可重试"
                        else -> "仅发送时长和结束状态"
                    }, 11, sun)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (!sending && (receipt == null || receipt == Status.OFFLINE)) {
                            RoundAction("发送到手机", mint) { once {
                                sending = true
                                scope.launch {
                                    try { receipt = WearTransport(context).send(summary) }
                                    finally { sending = false }
                                }
                            } }
                        }
                        RoundAction(if (vm.feedbackSaved) "修改反馈" else "填写反馈", panel) {
                            tap { vm.openFeedback() }
                        }
                    }
                } else {
                    Line(if (state.segments.isEmpty()) "未开始休息" else "时长异常，无法发送", 12, mist)
                }
                if (compact() && vm.feedbackSaved) {
                    Line("反馈已存 · ${page.time}", 10, mint)
                } else {
                    if (vm.feedbackSaved) Line("反馈已保存在手表", 11, mint)
                    Line(page.time, 12, mist)
                }
                Pill("回到首页", panel) { once(home) }
                if (!sending && summary != null && receipt != Status.COMMITTED) {
                    Pill("保存待发并开新轮", panel) { once {
                        if (vm.saveCurrentAsPending()) home()
                    } }
                }
                if (!sending) Pill("清除本轮", panel) { tap { clear = true } }
            }
            else -> {
                Line(page.title, if (compact()) 14 else 17, accent, true)
                Line(page.time, 28, Color.White, true)
                Line(page.description, 11, mist)
                vm.commands().forEachIndexed { i, command ->
                    Pill(command.label, if (i == 0) accent else panel) { tap(command.run) }
                }
            }
        }
    }
}

/** Place both primary actions on the widest line of the round display. */
@Composable
private fun RowScope.RoundAction(label: String, color: Color, onTap: () -> Unit) {
    val shortSend = compact() && label == "发送到手机"
    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(color)
        .then(if (shortSend) Modifier.semantics { contentDescription = label } else Modifier)
        .clickable(role = Role.Button, onClick = onTap).padding(3.dp),
        contentAlignment = Alignment.Center) {
        Line(if (shortSend) "发到手机" else label, if (compact()) 12 else 13, if (color == mint) night else Color.White, true)
    }
}

/** A selectable preset in the INTRO screen. */
@Composable
private fun RowScope.Choice(label: String, active: Boolean, onTap: () -> Unit) {
    Box(Modifier.weight(1f).heightIn(min = 38.dp).clip(CircleShape)
        .background(if (active) panel else night)
        .semantics { contentDescription = if (active) "$label，已选" else label }
        .clickable(role = Role.RadioButton, onClick = onTap),
        contentAlignment = Alignment.Center) {
        Line(label, 13, if (active) sun else mist, true)
    }
}

/** 待发摘要列表：手动重发（每次一条）、按结果移除，明确放弃前二次确认。 */
@Composable
private fun PendingList(vm: WatchViewModel, once: (() -> Unit) -> Unit, home: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var sendingId by remember { mutableStateOf<String?>(null) }
    var receipts by remember { mutableStateOf<Map<String, Status>>(emptyMap()) }
    var confirming by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = confirming != null) { confirming = null }

    Face(revision) {
        val summaries = vm.pendingSummaries()
        Line("待发记录", 16, mint, true)
        Line("手动重发 · 每次一条", 11, mist)
        if (summaries.isEmpty()) {
            Line("没有待发记录", 12, mist)
        }
        summaries.forEach { s ->
            if (confirming == s.id) {
                Line("放弃这条待发？", 14, sun, true)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    RoundAction("放弃", sun) { once {
                        vm.abandonPending(s.id)
                        confirming = null
                        revision++
                    } }
                    RoundAction("取消", panel) { confirming = null }
                }
            } else {
                Line("散步 ${s.walkSec} 秒 · 静休 ${s.quietSec} 秒", 12)
                Line(receipts[s.id]?.let {
                    when (it) {
                        Status.COMMITTED -> "手机已保存"
                        Status.DISCARDED -> "手机已删除此记录"
                        Status.CONFLICT -> "记录冲突，未覆盖"
                        Status.OFFLINE -> "未获回执，可重试"
                        else -> null
                    }
                } ?: "未发送 · ${s.outcome.name}", 11, sun)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (sendingId != s.id) {
                        RoundAction("重发", mint) { once {
                            sendingId = s.id
                            scope.launch {
                                val status = WearTransport(context).send(s)
                                receipts = receipts + (s.id to status)
                                vm.onPendingReceipt(s.id, status)
                                sendingId = null
                                revision++
                            }
                        } }
                        RoundAction("放弃", panel) { confirming = s.id }
                    } else {
                        Line("发送中…", 11, mist)
                    }
                }
            }
        }
        Pill("返回", panel) { home() }
    }
}
