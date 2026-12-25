package dev.samurai.thermo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private val DEGREE_STEPS = listOf(5, 10, 20, 25, 50, 100, 200)
private val MINUTE_STEPS = listOf(1, 2, 5, 10, 15, 30, 60, 120, 180, 240, 360, 480)

@Composable
fun Graph(points: List<Reading>, goal: Double?, forecast: Ahead?, modifier: Modifier = Modifier) {
    var touched by remember { mutableStateOf<Reading?>(null) }
    // Readings get at least a third of the width, and all of it under a finger.
    val ahead = forecast?.takeIf { touched == null && it.high - points.last().time <= 2 * (points.last().time - points.first().time) }
    val current by rememberUpdatedState(points)
    val measurer = rememberTextMeasurer()
    val small = Look.type.copy(color = Look.dim, fontSize = 12.sp)
    val shown = touched

    Column(modifier.fillMaxWidth().background(Look.surface, RoundedCornerShape(22.dp)).padding(16.dp, 13.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            Key(Look.meat, "Meat" + (shown?.let { " ${degrees(it.meat)}°" } ?: ""))
            Key(Look.ambient, "Ambient" + (shown?.let { " ${degrees(it.ambient)}°" } ?: ""))
            if (goal != null && shown == null) Key(Look.goal, "Target", dashed = true)
        }
        Canvas(
            Modifier.fillMaxWidth().padding(top = 8.dp).weight(1f)
                .semantics { contentDescription = "Meat and ambient temperature over this cook" + (ahead?.let { ", and the forecast: ready around ${it.time}" } ?: "") + ". Drag sideways to read values." }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val left = leftEdge(); val right = size.width - rightEdge()
                        fun show(x: Float) {
                            val all = current
                            val span = span(all, null)
                            val t = all.first().time + ((x - left) / (right - left) * span).toLong()
                            touched = all.minBy { abs(it.time - t) }
                        }
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() } ?: return@awaitEachGesture
                        show(slop.position.x)
                        horizontalDrag(slop.id) { it.consume(); show(it.position.x) }
                        touched = null
                    }
                },
        ) {
            val left = leftEdge(); val right = size.width - rightEdge()
            val top = 10.dp.toPx(); val bottom = size.height - 7.dp.toPx() - 17.sp.toPx()
            val start = points.first().time
            val span = span(points, ahead)

            var high = shown(points.maxOf { maxOf(it.meat, it.ambient) })
            var low = minOf(0.0, shown(points.minOf { minOf(it.meat, it.ambient) }))
            if (goal != null) high = maxOf(high, shown(goal))
            val lines = ((bottom - top) / 26.sp.toPx()).coerceIn(1.5f, 6f)
            val step = DEGREE_STEPS.firstOrNull { (high - low) / it <= lines } ?: DEGREE_STEPS.last()
            high = ceil((high + step * .2) / step) * step
            low = floor(low / step) * step
            fun x(t: Long) = left + (t - start).toFloat() / span * (right - left)
            fun level(v: Double) = (top + (high - v) / (high - low) * (bottom - top)).toFloat()
            fun y(c: Double) = level(shown(c))

            var v = low
            while (v <= high) {
                drawLine(if (v == low) Look.axis else Look.grid, Offset(left, level(v)), Offset(right, level(v)), 1.dp.toPx())
                // Every other line is enough, unless there are only a few.
                if ((high - low) / step < 3 || (v / step).roundToInt() % 2 == 0) {
                    val text = measurer.measure("${v.toInt()}°", small)
                    drawText(text, topLeft = Offset(left - text.size.width - 7.dp.toPx(), level(v) - text.size.height / 2))
                }
                v += step
            }
            val room = maxOf(2, ((right - left) / 72.dp.toPx()).toInt())
            val every = (MINUTE_STEPS.firstOrNull { span / 60_000.0 / it <= room } ?: MINUTE_STEPS.last()) * 60_000L
            val zone = ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(start)).totalSeconds * 1000L
            var t = ceil((start + zone).toDouble() / every).toLong() * every - zone
            while (t <= start + span) {
                val text = measurer.measure(clockTime(t), small)
                // Leaves room for the time under the finger.
                if (shown == null || abs(x(t) - x(shown.time)) > text.size.width + 8.dp.toPx())
                    drawText(text, topLeft = Offset(x(t) - text.size.width / 2, size.height - text.size.height))
                t += every
            }
            if (goal != null) {
                dots(Look.goal, Offset(left, y(goal)), Offset(right, y(goal)))
            }
            val last = points.last()
            // Until the forecast catches up with a new target or a returning signal, only its room is kept.
            if (goal != null && ahead != null && ahead.path.last().let { it.second == goal && it.first > last.time }) {
                val end = ahead.path.last().first
                drawLine(Look.goal.copy(alpha = .22f), Offset(x(maxOf(ahead.low, last.time)), y(goal)), Offset(x(ahead.high), y(goal)), 8.dp.toPx(), StrokeCap.Round)
                val line = Path().apply {
                    moveTo(x(last.time), y(last.meat))
                    for ((t, v) in ahead.path) if (t > last.time) lineTo(x(t), y(v))
                }
                drawPath(line, Look.meat, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 6.dp.toPx()))))
                drawCircle(Look.goal, 4.5.dp.toPx(), Offset(x(end), y(goal)))
                val text = measurer.measure(ahead.time, small.copy(color = Look.ink))
                val beside = maxOf(x(end) - text.size.width / 2, x(last.time) + 9.dp.toPx())     // clear of the newest dots
                drawText(text, topLeft = Offset(minOf(beside, size.width - text.size.width), y(goal) - text.size.height - 8.dp.toPx()))
            }

            fun series(color: Color, filled: Boolean, value: (Reading) -> Double) {
                val line = Path(); val fill = Path()
                var from = 0f; var last: Reading? = null; var lastX = 0f
                fun close() { if (last != null) { fill.lineTo(lastX, bottom); fill.lineTo(from, bottom); fill.close() } }
                for (p in points) {
                    val px = x(p.time); val before = last
                    if (before == null || p.time - before.time > Alarm.STALE) {   // leave a hole where the signal was lost
                        close(); from = px
                        line.moveTo(px, y(value(p))); fill.moveTo(px, y(value(p)))
                    } else if (px - lastX >= 1.5f || p === points.last()) {
                        line.lineTo(px, y(value(p))); fill.lineTo(px, y(value(p)))
                    } else { last = p.copy(meat = before.meat, ambient = before.ambient); continue }
                    last = p; lastX = px
                }
                close()
                if (filled) drawPath(fill, color.copy(alpha = .10f))
                drawPath(line, color, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            series(Look.ambient, false) { it.ambient }
            series(Look.meat, true) { it.meat }

            val mark = shown ?: points.last()
            if (shown != null) {
                drawLine(Look.axis, Offset(x(mark.time), top), Offset(x(mark.time), bottom), 1.dp.toPx())
                val text = measurer.measure(clockTime(mark.time), small.copy(color = Look.ink))
                drawText(text, topLeft = Offset(x(mark.time) - text.size.width / 2, size.height - text.size.height))
            }
            for ((color, value) in listOf(Look.ambient to mark.ambient, Look.meat to mark.meat)) {
                drawCircle(color, 4.5.dp.toPx(), Offset(x(mark.time), y(value)))
            }
            // Label the newest values, unless they would sit on top of each other.
            if (shown == null && ahead == null && abs(y(mark.meat) - y(mark.ambient)) > 16.dp.toPx()) for (value in listOf(mark.meat, mark.ambient)) {
                val text = measurer.measure("${degrees(value)}°", small.copy(color = Look.ink))
                drawText(text, topLeft = Offset(x(mark.time) + 9.dp.toPx(), y(value) - text.size.height / 2))
            }
        }
    }
}

private fun DrawScope.dots(color: Color, from: Offset, to: Offset) =
    drawLine(color, from, to, 1.8.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(.1f, 6.dp.toPx())))

// Room for the numbers beside the graph, which grow with the phone's text size.
private fun Density.leftEdge() = 8.dp.toPx() + 2.2f * 12.sp.toPx()
private fun Density.rightEdge() = 10.dp.toPx() + 3 * 12.sp.toPx()

/** At least 5 minutes, so the first readings don't stretch across the whole graph. */
private fun span(points: List<Reading>, ahead: Ahead?) = maxOf(maxOf(points.last().time, ahead?.high ?: 0) - points.first().time, 300_000L)

@Composable
private fun Key(color: Color, text: String, dashed: Boolean = false) = Row(verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.padding(end = 7.dp).size(16.dp, 6.dp)) {
        val from = Offset(2.dp.toPx(), center.y); val to = Offset(size.width - 2.dp.toPx(), center.y)
        if (dashed) dots(color, from, to) else drawLine(color, from, to, 3.5.dp.toPx(), StrokeCap.Round)
    }
    Words(text)
}
