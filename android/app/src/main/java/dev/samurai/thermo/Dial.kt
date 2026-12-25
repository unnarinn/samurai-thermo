package dev.samurai.thermo

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// Drawn on a 380 x 350 grid: 0 to 100 °C over 270 degrees.
private const val WIDTH = 380f
private const val HEIGHT = 350f

/** Width to height, with the target below the ring. */
const val DIAL_SHAPE = WIDTH / 372f
private val CENTER = Offset(190f, 190f)
private const val RADIUS = 146f
private const val THICK = 18f
private const val LIGHT = 30f

private fun at(temp: Float, radius: Float): Offset {
    val a = (135 + temp * 2.7f) * PI.toFloat() / 180
    return CENTER + Offset(cos(a), sin(a)) * radius
}

private fun DrawScope.ring(color: Color, from: Float, to: Float) = drawArc(
    color, 135 + from * 2.7f, maxOf(to - from, .01f) * 2.7f, false,
    CENTER - Offset(RADIUS, RADIUS), Size(2 * RADIUS, 2 * RADIUS), style = Stroke(THICK, cap = StrokeCap.Round))

/** A soft patch of light on the ring, up to [head]. It fades out both ways. */
private fun DrawScope.light(color: Color, head: Float, limit: Float) {
    val tail = head - LIGHT; val from = maxOf(0f, tail); val to = minOf(limit, head)
    if (from >= to) return
    val clear = color.copy(alpha = 0f)
    fun stop(share: Float) = .25f + LIGHT * share * 2.7f / 360
    rotate(135 + tail * 2.7f - 90, CENTER) {     // a quarter turn off, so the gradient's seam isn't on the light
        drawArc(
            Brush.sweepGradient(stop(0f) to clear, stop(.6f) to color, stop(1f) to clear, center = CENTER),
            90 + (from - tail) * 2.7f, (to - from) * 2.7f, false,
            CENTER - Offset(RADIUS, RADIUS), Size(2 * RADIUS, 2 * RADIUS), style = Stroke(THICK, cap = StrokeCap.Round))
    }
}

/** The temperature a touch points at, or null in the gap at the bottom. A drag may run a little past the ends, a tap may not. */
private fun tempAt(p: Offset, past: Float = 0f): Double? {
    val v = p - CENTER
    val turn = (atan2(v.y, v.x) * 180 / PI - 135 + 720) % 360
    return when {
        turn <= 270 -> step(turn / 2.7).coerceIn(1.0, 100.0)
        turn < 270 + past -> 100.0
        turn > 360 - past -> 1.0
        else -> null
    }
}

/** While the target is held, [picker] says what is shown instead of what is set. */
@Composable
fun Dial(set: CookState, onGoal: (Double) -> Unit, picker: Picker, modifier: Modifier = Modifier, target: @Composable () -> Unit) {
    val s = picker.goal?.let { set.copy(goal = it, alarm = set.alarm.copy(done = Alarm.hit(set.latest?.meat ?: 0.0, it), reached = false, under = false)) } ?: set
    val live = !s.alarm.stale
    val meat = s.latest?.meat?.toFloat()
    val searching = s.latest == null && (s.radio == Radio.On || s.radio == Radio.Linking)

    val shown = remember { Animatable(0f) }          // the ring fills up to the reading
    val run = remember { Animatable(1f) }            // a light runs round once when the meat gets warmer
    var previous by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(meat) {
        val before = previous
        previous = meat
        if (meat == null) { shown.snapTo(0f); return@LaunchedEffect }
        run.snapTo(1f)
        shown.animateTo(meat, tween(if (before == null) 900 else 300))
        if (before == null || meat > before) { run.snapTo(0f); run.animateTo(1f, tween(1700, easing = LinearEasing)) }
    }
    val search = if (searching) rememberInfiniteTransition("search").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), "search") else null

    val done = s.alarm.done && !s.alarm.under
    val lit by animateColorAsState(if (!live) Look.dim else if (done) Look.done else Look.meat, tween(600), "lit")
    var dragging by remember { mutableStateOf(false) }
    val knob by key(s.goal == null) {   // a new marker appears in place
        animateFloatAsState(s.goal?.toFloat() ?: 0f, if (dragging) snap() else tween(250), label = "knob")
    }
    val knobSize by animateFloatAsState(if (dragging) 17f else 13f, label = "knobSize")

    val haptics = LocalHapticFeedback.current
    val goal by rememberUpdatedState(s.goal)
    val setGoal by rememberUpdatedState(onGoal)
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(DIAL_SHAPE)) {
        val unit = maxWidth / WIDTH
        val density = LocalDensity.current
        fun size(n: Int) = with(density) { (unit * n).toSp() }   // text in the dial scales with the dial
        val scaleStyle = Look.type.copy(color = Look.dim, fontSize = size(13))

        Canvas(
            Modifier.fillMaxWidth().aspectRatio(WIDTH / HEIGHT)
                .semantics {
                    contentDescription = (if (meat == null) "No reading" else (if (live) "" else "Old reading. ") + "Meat ${degrees(meat.toDouble())} degrees") +
                        (s.goal?.let { ", target ${goalText(it)} degrees" } ?: ", no target")
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val k = size.width / WIDTH
                        val down = awaitFirstDown()
                        val p = down.position / k
                        val old = goal
                        val fromMarker = if (old == null) 999f else (p - at(old.toFloat(), RADIUS)).getDistance()
                        if (old != null && fromMarker < 28) {
                            // Drag the marker along the ring. A finger that first moves across the ring is scrolling.
                            var across = false
                            val start = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                val move = change.position / k - p
                                val out = (p - CENTER) / (p - CENTER).getDistance()
                                if (!across && abs(move.x * out.y - move.y * out.x) > abs(move.x * out.x + move.y * out.y)) change.consume() else across = true
                            }
                            if (start != null) {
                                dragging = true
                                var last: Double = old
                                fun follow(change: PointerInputChange) {
                                    if (change.id != down.id) return   // a second finger
                                    change.consume()
                                    val t = tempAt(change.position / k, past = 10f)
                                    if (t != null && t != last && abs(t - last) < 50) {
                                        last = t
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                        setGoal(t)
                                    }
                                }
                                try { follow(start); drag(start.id, ::follow) } finally { dragging = false }
                                return@awaitEachGesture
                            }
                            if (across) return@awaitEachGesture
                        }
                        // Otherwise a tap on the ring sets the target there.
                        if (fromMarker < 13 || (p - CENTER).getDistance() !in 122f..180f) return@awaitEachGesture
                        val lifted = currentEvent.changes.firstOrNull { it.id == down.id }?.takeIf { it.changedToUp() }
                        val up = lifted ?: if (fromMarker < 28) return@awaitEachGesture else waitForUpOrCancellation() ?: return@awaitEachGesture
                        if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                        val t = tempAt(up.position / k) ?: return@awaitEachGesture
                        up.consume()
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        setGoal(t)
                    }
                },
        ) {
            val k = size.width / WIDTH
            scale(k, Offset.Zero) {
                ring(Look.off, 0f, 100f)
                if (search != null) light(Look.meat.copy(alpha = .7f), search.value * 130, 100f)
                val filled = shown.value.coerceIn(0f, 100f)
                if (meat != null && filled > 0) {
                    ring(lit.copy(alpha = if (live) 1f else .45f), 0f, filled)
                    if (live && run.value < 1) light(Color.White.copy(alpha = .22f), run.value * 130, filled)
                }
                if (s.goal != null) {
                    drawCircle(Look.page, knobSize + 1, at(knob, RADIUS))
                    drawCircle(if (live || meat == null) Look.goal else lerp(Look.page, Look.goal, .5f), knobSize - 3, at(knob, RADIUS))
                }
            }
            for (t in if (Settings.fahrenheit) 50..200 step 50 else 0..100 step 20) {
                val text = measurer.measure(t.toString(), scaleStyle)
                drawText(text, topLeft = at(inside(t.toDouble()).toFloat(), 178f) * k - Offset(text.size.width / 2f, text.size.height / 2f))
            }
        }

        Box(Modifier.fillMaxWidth().aspectRatio(WIDTH / HEIGHT), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val silent = Modifier.clearAndSetSemantics {}   // the ring already reads this out
                Words("Meat", silent, size = size(15))
                Words(
                    if (meat == null) "–" else "${degrees(meat.toDouble())}°",
                    silent.padding(start = if (meat == null) 0.dp else unit * 16),   // the degree sign shouldn't push the number off center
                    size = size(80), weight = FontWeight.Medium, tight = true,
                    color = if (!live) Look.old else if (done) lit else Look.ink,
                )
                val picked = picker.words
                Words(
                    when {
                        picked != null -> picked
                        s.alarm.ringing && s.alarm.reached -> "Target reached"
                        !live && s.radio == Radio.Linking -> "Connecting"
                        searching -> "Looking for the thermometer"
                        meat == null || !live -> if (s.radio == Radio.NoProbe) "Probe lost" else "No signal"
                        s.goal == null -> "Tap the ring to set a target"
                        done -> "Target reached"
                        else -> "${apart(s.goal - meat)}° to go"
                    },
                    // Read out what matters, not every change of the temperature.
                    if (!live || done) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                    size = size(if (picked == null) 15 else 18), color = if (picked == null) Look.dim else Look.ink,
                    weight = if (picked == null) FontWeight.Normal else FontWeight.SemiBold, tight = picked != null,
                )
            }
        }
        // On a small dial the target shrinks with it, so it still fits in the gap.
        // Not while it's held: a new density cuts off the gesture.
        val shrink = remember { floatArrayOf(0f) }
        if (!picker.held || shrink[0] == 0f) shrink[0] = (maxWidth / 330.dp).coerceAtMost(1f)
        CompositionLocalProvider(LocalDensity provides Density(density.density * shrink[0], density.fontScale)) {
            Box(Modifier.align(Alignment.BottomCenter)) { target() }
        }
    }
}
