package cn.songyixia.wear

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchApp() }
    }
}

private val ink = Color(0xFF0A221F)
private val green = Color(0xFFCAFAA0)
private val soft = Color(0xFFE1F0E9)

@Composable
private fun Line(label: String, size: Int, color: Color, bold: Boolean = false) {
    BasicText(label, style = TextStyle(fontSize = size.sp, color = color, textAlign = TextAlign.Center,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
}

@Composable
private fun ActionButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(if (primary) green else Color.White)
        .clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        Line(label, 14, ink, true)
    }
}

@Composable
fun WatchApp() {
    val context = LocalContext.current.applicationContext
    val vm = remember {
        WatchViewModel(
            wallClock = { System.currentTimeMillis() },
            elapsedClock = { SystemClock.elapsedRealtime() },
            bootId = { (System.currentTimeMillis() - SystemClock.elapsedRealtime()).toString() },
            store = PrefsWatchStore(context)
        )
    }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }

    key(tick) {
        Box(Modifier.fillMaxSize().background(ink), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth(.86f).verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    !vm.hasSession -> StartScreen(vm)
                    vm.screen == WatchViewModel.Screen.FEEDBACK -> FeedbackScreen(vm)
                    else -> StateScreen(vm)
                }
            }
        }
    }
}

@Composable
private fun StartScreen(vm: WatchViewModel) {
    Line("松一下", 20, Color.White, true)
    Spacer(Modifier.height(2.dp))
    Line("空档散步与离屏短休", 13, soft)
    Line("离线可用 · 数据仅存本机", 11, Color(0xFF9AD3BE))
    Spacer(Modifier.height(6.dp))
    ActionButton("开始课间休息（8 分钟）", primary = true) { vm.startSession(480, 120) }
}

@Composable
private fun StateScreen(vm: WatchViewModel) {
    val page = vm.page()
    val deadline = vm.state?.deadlineMs
    val meta = buildString {
        append("离线 · 待发 ${vm.pendingCount} 条")
        deadline?.let { append(" · 截止 ${formatClock(it)}") }
    }
    Line(meta, 11, Color(0xFF9AD3BE))
    Line(page.title, 18, Color.White, true)
    Line(page.time, 26, green, true)
    Line(page.description, 12, soft)
    Spacer(Modifier.height(2.dp))
    vm.commands().forEachIndexed { i, command ->
        ActionButton(command.label, primary = i == 0) { command.run() }
    }
}

@Composable
private fun FeedbackScreen(vm: WatchViewModel) {
    val question = if (vm.feedbackQuestion == 1) "这次更轻松吗？" else "还愿意再来吗？"
    Line(question, 18, Color.White, true)
    Line("可跳过 · 未答记为空", 11, Color(0xFF9AD3BE))
    Spacer(Modifier.height(2.dp))
    listOf("是" to true, "没有" to false, "跳过" to null).forEachIndexed { i, (label, value) ->
        ActionButton(label, primary = i == 0) { vm.answerFeedback(value) }
    }
}

private fun formatClock(epochMs: Long): String =
    DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMs))
