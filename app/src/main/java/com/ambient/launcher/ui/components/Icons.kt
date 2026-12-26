package com.ambient.launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.ambient.launcher.weather.WeatherKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Hand-drawn line icons (no icon font or vector library dependency). */

@Composable
fun GearIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val s = min(size.width, size.height)
    val c = center
    val stroke = s * 0.075f
    val teeth = 8
    val outer = s * 0.46f
    val inner = s * 0.36f
    val path = Path()
    val steps = teeth * 4
    for (i in 0..steps) {
        val a = (i.toFloat() / steps) * 2 * PI - PI / 2 + PI / steps
        // Square-ish teeth: alternate outer/inner radius in pairs.
        val r = if ((i / 2) % 2 == 0) outer else inner
        val p = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, color, style = Stroke(width = stroke, join = StrokeJoin.Round))
    drawCircle(color, radius = s * 0.14f, center = c, style = Stroke(width = stroke))
}

/** A small downward chevron, for "more below" hints. */
@Composable
fun ChevronDownIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(w * 0.15f, h * 0.35f)
        lineTo(w * 0.5f, h * 0.68f)
        lineTo(w * 0.85f, h * 0.35f)
    }
    drawPath(path, color, style = Stroke(width = min(w, h) * 0.14f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
fun MoreIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val s = min(size.width, size.height)
    val r = s * 0.075f
    val gap = s * 0.27f
    for (i in -1..1) drawCircle(color, r, Offset(center.x + i * gap, center.y))
}

@Composable
fun AppsIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val s = min(size.width, size.height)
    for (row in -1..1) for (column in -1..1) {
        drawCircle(color, s * 0.085f, Offset(center.x + column * s * 0.31f, center.y + row * s * 0.31f))
    }
}

@Composable
fun WallpaperIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val s = min(size.width, size.height)
    val stroke = Stroke(width = s * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawRoundRect(color, Offset(s * 0.08f, s * 0.16f), Size(s * 0.84f, s * 0.68f), CornerRadius(s * 0.13f), style = stroke)
    drawCircle(color, s * 0.07f, Offset(s * 0.33f, s * 0.38f), style = stroke)
    val hills = Path().apply {
        moveTo(s * 0.12f, s * 0.76f)
        lineTo(s * 0.36f, s * 0.56f)
        lineTo(s * 0.48f, s * 0.66f)
        lineTo(s * 0.66f, s * 0.46f)
        lineTo(s * 0.88f, s * 0.68f)
    }
    drawPath(hills, color, style = stroke)
}

@Composable
fun MoonIcon(modifier: Modifier, color: Color = Color.White) = WeatherIcon(WeatherKind.CLEAR, isDay = false, modifier, color)

@Composable
fun InputIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val s = min(size.width, size.height)
    val stroke = Stroke(width = s * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val plug = Path().apply {
        moveTo(s * 0.2f, s * 0.12f)
        lineTo(s * 0.8f, s * 0.12f)
        lineTo(s * 0.8f, s * 0.46f)
        lineTo(s * 0.66f, s * 0.64f)
        lineTo(s * 0.34f, s * 0.64f)
        lineTo(s * 0.2f, s * 0.46f)
        close()
    }
    drawPath(plug, color, style = stroke)
    drawLine(color, Offset(s * 0.5f, s * 0.64f), Offset(s * 0.5f, s * 0.9f), stroke.width, StrokeCap.Round)
}

/** Two rounded bars. */
@Composable
fun PauseIcon(modifier: Modifier, color: Color = Color.White) = Canvas(modifier) {
    val s = min(size.width, size.height)
    val bar = Size(s * 0.24f, s * 0.8f)
    val top = center.y - bar.height / 2
    for (x in listOf(center.x - s * 0.34f, center.x + s * 0.1f)) {
        drawRoundRect(color, Offset(x, top), bar, CornerRadius(s * 0.07f))
    }
}

@Composable
fun WeatherIcon(kind: WeatherKind, isDay: Boolean, modifier: Modifier, color: Color = Color.White) =
    Canvas(modifier) {
        val s = min(size.width, size.height)
        val stroke = Stroke(width = s * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            WeatherKind.CLEAR -> if (isDay) sun(center, s * 0.5f, color, stroke) else moon(center, s * 0.42f, color, stroke)
            WeatherKind.PARTLY_CLOUDY -> {
                if (isDay) sun(Offset(s * 0.36f, s * 0.36f), s * 0.34f, color, stroke)
                else moon(Offset(s * 0.38f, s * 0.36f), s * 0.28f, color, stroke)
                cloud(Offset(s * 0.58f, s * 0.66f), s * 0.62f, color, stroke)
            }
            WeatherKind.CLOUDY -> cloud(Offset(center.x, s * 0.56f), s * 0.86f, color, stroke)
            WeatherKind.FOG -> for (i in 0..2) {
                val y = s * (0.3f + i * 0.2f)
                drawLine(color, Offset(s * 0.12f, y), Offset(s * 0.88f, y), stroke.width, StrokeCap.Round)
            }
            WeatherKind.DRIZZLE, WeatherKind.RAIN -> {
                cloud(Offset(center.x, s * 0.42f), s * 0.8f, color, stroke)
                val n = if (kind == WeatherKind.RAIN) 3 else 2
                for (i in 0 until n) {
                    val x = s * (0.3f + i * 0.2f + if (n == 2) 0.1f else 0f)
                    drawLine(color, Offset(x, s * 0.72f), Offset(x - s * 0.06f, s * 0.9f), stroke.width, StrokeCap.Round)
                }
            }
            WeatherKind.SNOW -> {
                cloud(Offset(center.x, s * 0.42f), s * 0.8f, color, stroke)
                for (i in 0..2) drawCircle(color, s * 0.045f, Offset(s * (0.3f + i * 0.2f), s * 0.82f))
            }
            WeatherKind.THUNDER -> {
                cloud(Offset(center.x, s * 0.4f), s * 0.8f, color, stroke)
                val bolt = Path().apply {
                    moveTo(s * 0.52f, s * 0.6f); lineTo(s * 0.42f, s * 0.78f); lineTo(s * 0.54f, s * 0.78f); lineTo(s * 0.46f, s * 0.95f)
                }
                drawPath(bolt, color, style = stroke)
            }
        }
    }

private fun DrawScope.sun(c: Offset, d: Float, color: Color, stroke: Stroke) {
    drawCircle(color, d * 0.22f, c, style = stroke)
    for (i in 0 until 8) {
        val a = i * PI / 4
        val r1 = d * 0.36f
        val r2 = d * 0.48f
        drawLine(
            color,
            Offset(c.x + r1 * cos(a).toFloat(), c.y + r1 * sin(a).toFloat()),
            Offset(c.x + r2 * cos(a).toFloat(), c.y + r2 * sin(a).toFloat()),
            stroke.width, StrokeCap.Round,
        )
    }
}

private fun DrawScope.moon(c: Offset, r: Float, color: Color, stroke: Stroke) {
    val path = Path().apply {
        addArc(androidx.compose.ui.geometry.Rect(c, r), 60f, 250f)
    }
    drawPath(path, color, style = stroke)
    drawArc(
        color, startAngle = 290f, sweepAngle = -160f, useCenter = false,
        topLeft = Offset(c.x - r * 0.35f, c.y - r * 0.95f), size = Size(r * 1.3f, r * 1.3f), style = stroke,
    )
}

private fun DrawScope.cloud(c: Offset, w: Float, color: Color, stroke: Stroke) {
    val h = w * 0.5f
    val left = c.x - w / 2
    val bottom = c.y + h / 2
    val path = Path().apply {
        moveTo(left + w * 0.2f, bottom)
        lineTo(left + w * 0.8f, bottom)
        arcTo(androidx.compose.ui.geometry.Rect(left + w * 0.62f, bottom - h * 0.72f, left + w * 0.98f, bottom), 90f, -180f, false)
        arcTo(androidx.compose.ui.geometry.Rect(left + w * 0.28f, bottom - h * 1.1f, left + w * 0.76f, bottom - h * 0.25f), -20f, -160f, false)
        arcTo(androidx.compose.ui.geometry.Rect(left + w * 0.02f, bottom - h * 0.72f, left + w * 0.38f, bottom), -90f, -180f, false)
        close()
    }
    drawPath(path, color, style = stroke)
}
