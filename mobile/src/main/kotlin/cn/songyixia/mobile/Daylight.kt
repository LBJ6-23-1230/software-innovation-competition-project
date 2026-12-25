package cn.songyixia.mobile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

/** Original vector landscape. The top left is deliberately kept clear for the timer. */
@Composable
internal fun Daylight(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFFCDE9E5), Color(0xFFFFEAC4), Color(0xFFFFCB94))))
        val light = Offset(w * .787f, h * .394f)
        val r = minOf(w * .09f, h * .145f)
        drawCircle(Color(0x33FFF8DE), r * 1.65f, light)
        drawCircle(Color(0x55FFF8DE), r * 1.25f, light)
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFC868), Color(0xFFFF9952)),
            light.y - r, light.y + r), r, light)
        scale(w / 360f, h / 232f, Offset.Zero) {
            fun field(color: Long, y: Float, path: Path.() -> Unit) {
                drawPath(Path().apply {
                    moveTo(0f, y)
                    path()
                    lineTo(360f, 232f)
                    lineTo(0f, 232f)
                    close()
                }, Color(color))
            }
            fun bird(x: Float, y: Float, span: Float) {
                drawPath(Path().apply {
                    moveTo(x - span, y - 2)
                    quadraticTo(x - 2, y - 2, x, y + 2)
                    quadraticTo(x + 2, y - 3, x + span, y - 4)
                }, Color(0xFF47726C), style = Stroke(width = 1.35f, cap = StrokeCap.Round))
            }
            bird(215f, 60f, 7f)
            bird(236f, 48f, 5f)
            bird(236f, 71f, 4f)
            field(0xFFA7C4AE, 150f) {
                cubicTo(72f, 142f, 80f, 178f, 162f, 145f)
                cubicTo(214f, 124f, 237f, 99f, 262f, 111f)
                cubicTo(316f, 140f, 318f, 85f, 360f, 91f)
            }
            field(0xFF7DAF9F, 177f) {
                cubicTo(68f, 154f, 221f, 161f, 294f, 132f)
                cubicTo(325f, 120f, 336f, 100f, 360f, 108f)
            }
            field(0xFF568F80, 155f) {
                cubicTo(126f, 138f, 171f, 205f, 277f, 162f)
                quadraticTo(340f, 130f, 360f, 137f)
            }
            field(0xFF307465, 183f) {
                cubicTo(76f, 133f, 151f, 192f, 230f, 180f)
                cubicTo(305f, 169f, 316f, 155f, 360f, 149f)
            }
            fun tree(x: Float, y: Float, h: Float, color: Long) {
                drawPath(Path().apply {
                    moveTo(x, y - h)
                    for (dir in listOf(1, -1)) {
                        for (j in 0..3) {
                            val t = if (dir == 1) j else 3 - j
                            val side = x + dir * (.105f + .03f * t) * h
                            val base = y - (.63f - .2f * t) * h
                            if (dir == -1) lineTo(x - (side - x).div(dir) * .4f, base - h * .036f)
                            lineTo(side, base)
                            if (dir == 1) lineTo(x + (side - x) * .4f, base - h * .036f)
                        }
                        if (dir == 1) lineTo(x, y)
                    }
                    close()
                }, Color(color))
            }
            for (i in 0..12) tree(270f + 8f * i, 169f - i * 1.25f, 17f + (i * 17 % 9), 0xFF307465)
            field(0xFF195A50, 190f) {
                cubicTo(105f, 159f, 117f, 215f, 243f, 188f)
                quadraticTo(299f, 170f, 360f, 174f)
            }
            drawPath(Path().apply {
                moveTo(269f, 168f)
                cubicTo(195f, 181f, 327f, 185f, 224f, 203f)
                quadraticTo(140f, 218f, 133f, 232f)
                lineTo(78f, 232f)
                cubicTo(98f, 204f, 209f, 201f, 246f, 191f)
                cubicTo(281f, 182f, 215f, 176f, 269f, 168f)
            }, Color(0xFFFFDE9F))
            for (i in 0..6) tree(5f + i * 13f, 200f, 24f + (i * 17 % 25), 0xFF124A43)
            for (i in 0..5) tree(285f + i * 15f, 193f, 36f + (i * 19 % 32), 0xFF124A43)
            field(0xFF124A43, 194f) {
                quadraticTo(76f, 171f, 148f, 203f)
                cubicTo(89f, 210f, 100f, 231f, 45f, 232f)
                lineTo(219f, 232f)
                quadraticTo(281f, 172f, 360f, 179f)
            }
        }
    }
}

internal enum class Symbol { SUN, PATH, HISTORY, SETTINGS, WATCH, NEXT }

@Composable
internal fun Icon(symbol: Symbol, color: Color, dpSize: Int = 23) {
    Canvas(Modifier.size(dpSize.dp)) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            val pen = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x: Float, y: Float, x2: Float, y2: Float) =
                drawLine(color, Offset(x, y), Offset(x2, y2), 1.9f, cap = StrokeCap.Round)
            fun dot(x: Float, y: Float, r: Float) = drawCircle(color, r, Offset(x, y), style = pen)
            when (symbol) {
                Symbol.SUN -> {
                    drawPath(Path().apply { moveTo(5f, 15f); cubicTo(5f, 6f, 19f, 6f, 19f, 15f) }, color, style = pen)
                    line(2f, 15f, 22f, 15f)
                    line(6f, 19f, 18f, 19f)
                    line(12f, 3f, 12f, 5f)
                    line(3f, 7f, 4.5f, 8.5f)
                    line(21f, 7f, 19.5f, 8.5f)
                }
                Symbol.PATH -> {
                    dot(5f, 18f, 2.5f)
                    dot(19f, 6f, 2.5f)
                    drawPath(Path().apply {
                        moveTo(8f, 18f); lineTo(17f, 18f); cubicTo(22f, 18f, 22f, 12f, 17f, 12f)
                        lineTo(7f, 12f); cubicTo(2f, 12f, 2f, 6f, 7f, 6f); lineTo(16f, 6f)
                    }, color, style = pen)
                }
                Symbol.HISTORY -> {
                    dot(12f, 12f, 9f)
                    line(12f, 7f, 12f, 12f)
                    line(12f, 12f, 16f, 14f)
                }
                Symbol.SETTINGS -> {
                    for (y in listOf(7f, 17f)) {
                        val x = if (y == 7f) 9f else 15f
                        line(3f, y, x - 3, y); dot(x, y, 2.8f); line(x + 3, y, 21f, y)
                    }
                }
                Symbol.WATCH -> {
                    drawRoundRect(color, Offset(5f, 5f), androidx.compose.ui.geometry.Size(14f, 14f),
                        androidx.compose.ui.geometry.CornerRadius(5f), style = pen)
                    line(9f, 2f, 15f, 2f); line(9f, 22f, 15f, 22f)
                    line(12f, 9f, 12f, 12f); line(12f, 12f, 14f, 13f)
                }
                Symbol.NEXT -> {
                    line(4f, 12f, 20f, 12f)
                    line(14f, 6f, 20f, 12f)
                    line(14f, 18f, 20f, 12f)
                }
            }
        }
    }
}
