package cn.songyixia.wear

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.songyixia.sync.Scenario

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scenario = assets.open("demo-01.json").bufferedReader().use { Scenario(it.readText()) }
        setContent { WatchApp(scenario) }
    }
}

private val ink = Color(0xFF0A221F)
private val green = Color(0xFFCAFAA0)

@Composable
private fun Line(label: String, size: Int, color: Color, bold: Boolean = false) {
    BasicText(label, style = TextStyle(fontSize = size.sp, color = color, textAlign = TextAlign.Center,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
}

@Composable
fun WatchApp(scenario: Scenario) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val page = watchPage(scenario.frame(index))
    Box(Modifier.fillMaxSize().background(ink), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(.82f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Line("模拟  ·  $index / 7", 11, Color(0xFF9AD3BE))
            Line(page.title, 17, Color.White, true)
            Line(page.time, 25, green, true)
            Line(page.description, 12, Color(0xFFE1F0E9))
            Spacer(Modifier.height(1.dp))
            Box(Modifier.width(136.dp).heightIn(min = 40.dp).clip(RoundedCornerShape(24.dp))
                .background(green).clickable(role = Role.Button) { index = if (index < scenario.stream.size) index + 1 else 0 }
                .padding(5.dp), contentAlignment = Alignment.Center) {
                Line(page.primary, 14, ink, true)
            }
            Line("休息截止 10:28", 10, Color(0xFF9AD3BE))
        }
    }
}
