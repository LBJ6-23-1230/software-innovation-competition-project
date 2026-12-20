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
private fun Sunrise() {
    Canvas(Modifier.size(48.dp, 23.dp)) {
        val w = size.width
        val h = size.height
        drawCircle(sun, h * .42f, Offset(w * .56f, h * .48f))
        val hills = Path().apply {
            moveTo(0f, h * .55f)
            cubicTo(w * .4f, h * .24f, w * .50f, h * 1.21f, w, h * .46f)
            lineTo(w, h)
            lineTo(0f, h)
        }
        drawPath(hills, night)
        drawPath(Path().apply {
            moveTo(0f, h * .69f)
            cubicTo(w * .4f, h * .38f, w * .50f, h * 1.35f, w, h * .60f)
        }, mint, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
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

private enum class Screen { HOME, LENGTH, LIVE, DEMO }

@Composable
fun WatchApp(scenario: Scenario) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var duration by rememberSaveable { mutableIntStateOf(60) }
    var started by rememberSaveable { mutableLongStateOf(0L) }
    val resolver = LocalContext.current.contentResolver
    val boot = remember { Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1) }
    var sessionBoot by rememberSaveable { mutableIntStateOf(-1) }
    var lastTap by remember { mutableLongStateOf(-1000L) }
    fun once(action: () -> Unit) {
        val time = SystemClock.elapsedRealtime()
        if (time - lastTap < 350) return
        lastTap = time
        action()
    }
    fun home() { screen = Screen.HOME }
    BackHandler(enabled = screen == Screen.DEMO || screen == Screen.LENGTH) { home() }
    Box(Modifier.fillMaxSize().background(night), contentAlignment = Alignment.Center) {
        when (screen) {
            Screen.HOME -> Face(screen) {
                if (compact()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Sunrise()
                        Line(stringResource(R.string.app_name), 17, Color.White, true)
                    }
                } else {
                    Sunrise()
                    Line(stringResource(R.string.app_name), 21, Color.White, true)
                    Spacer(Modifier.height(1.dp))
                }
                Pill("原地静休") { once { screen = Screen.LENGTH } }
                Pill("课间演示", panel) { once { index = 0; screen = Screen.DEMO } }
            }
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
