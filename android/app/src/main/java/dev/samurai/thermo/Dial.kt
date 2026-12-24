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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Drawn on a 380 x 350 grid: 0 to 100 °C over 270 degrees, one tick per degree.
private const val WIDTH = 380f
private const val HEIGHT = 350f

/** Width to height, with the target below the ring. */
const val DIAL_SHAPE = WIDTH / 372f
private val CENTER = Offset(190f, 190f)

private fun at(temp: Float, radius: Float): Offset {
    val a = (135 + temp * 2.7f) * PI.toFloat() / 180
    return CENTER + Offset(cos(a), sin(a)) * radius
}

/** The temperature a touch points at, or null in the gap at the bottom. */
private fun tempAt(p: Offset): Int? {
    val v = p - CENTER
    val turn = (atan2(v.y, v.x) * 180 / PI - 135 + 720) % 360
    return when {
        turn <= 270 -> (turn / 2.7).roundToInt().coerceIn(1, 100)
        turn < 280 -> 100
        turn > 350 -> 1
        else -> null
    }
}

@Composable
fun Dial(s: CookState, onGoal: (Double) -> Unit, modifier: Modifier = Modifier, target: @Composable () -> Unit) {
    val live = !s.alarm.stale
    val meat = s.latest?.meat?.toFloat()
    val searching = s.latest == null && s.radio == Radio.On

    val shown = remember { Animatable(0f) }          // ticks sweep up to the reading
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

    val lit by animateColorAsState(if (!live) Look.dim else if (s.alarm.done) Look.done else Look.meat, tween(600), "lit")
    val nearness = if (s.goal == null || meat == null || !live) 0f else {
        val start = s.startMeat ?: meat.toDouble()
        (1 - (s.goal - meat) / maxOf(1.0, s.goal - start)).toFloat().coerceIn(0f, 1f)
    }
    val halo by animateColorAsState(
        if (!live) Color.Transparent else if (s.alarm.done) Look.done else lerp(Look.meat, Look.ambient, nearness), tween(1000), "halo")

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
        val scaleStyle = TextStyle(color = Look.dim, fontSize = size(13))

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
                        val fromMarker = if (old == null) 999f else (p - at(old.toFloat(), 149f)).getDistance()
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
                                var last = old.roundToInt()
                                fun follow(change: PointerInputChange) {
                                    if (change.id != down.id) return   // a second finger
                                    change.consume()
                                    val t = tempAt(change.position / k)
                                    if (t != null && t != last && abs(t - last) < 50) {
                                        last = t
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                        setGoal(t.toDouble())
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
                        setGoal(t.toDouble())
                    }
                },
        ) {
            val k = size.width / WIDTH
            drawCircle(Brush.radialGradient(listOf(halo.copy(alpha = halo.alpha * .17f), Color.Transparent), CENTER * k, 128 * k), 128 * k, CENTER * k)
            scale(k, Offset.Zero) {
                for (t in 0..100) {
                    val from = at(t.toFloat(), if (t % 10 == 0) 134f else 141f)
                    val to = at(t.toFloat(), 157f)
                    drawLine(Look.off, from, to, 3f, StrokeCap.Round)
                    if (search != null) {
                        // Looking for the thermometer: a soft light travels round the empty ring.
                        val behind = ((search.value * 1.25f - t / 100f)).let { if (it < 0) 1f else it }
                        if (behind < .25f) drawLine(Look.meat.copy(alpha = .75f * (1 - behind / .25f)), from, to, 3f, StrokeCap.Round)
                    }
                    if (meat != null && t <= shown.value) {
                        val bright = if (shown.value > 0) .35f + .65f * (t / shown.value).pow(1.6f) else 1f
                        val flash = (1 - abs(run.value * 125 - t - 6) / 12).coerceIn(0f, 1f).takeIf { run.value < 1 && live } ?: 0f
                        if (live && t == floor(shown.value).toInt() && (s.goal == null || abs(t - knob) > 3)) drawLine(lit.copy(alpha = .22f), from, to, 9f, StrokeCap.Round)
                        drawLine(lerp(lit, Color(0xFFD6EAFF), flash).copy(alpha = if (live) bright else bright * .45f), from, to, 3f, StrokeCap.Round)
                    }
                }
                if (s.goal != null) {
                    drawCircle(Look.page, knobSize + 2, at(knob, 149f))
                    drawCircle(if (live || meat == null) Look.goal else lerp(Look.page, Look.goal, .5f), knobSize - 2, at(knob, 149f))
                }
            }
            for (t in 0..100 step 20) {
                val text = measurer.measure(t.toString(), scaleStyle)
                drawText(text, topLeft = at(t.toFloat(), 178f) * k - Offset(text.size.width / 2f, text.size.height / 2f))
            }
        }

        Box(Modifier.fillMaxWidth().aspectRatio(WIDTH / HEIGHT), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val silent = Modifier.clearAndSetSemantics {}   // the ring already reads this out
                Words("Meat", silent, size = size(15))
                Words(
                    if (meat == null) "–" else "${degrees(meat.toDouble())}°", silent,
                    size = size(76), weight = FontWeight.SemiBold,
                    color = if (live) lerp(Color(0xFFF1EEE9), halo, .24f) else Look.dim.copy(alpha = .6f),
                )
                Words(
                    when {
                        searching -> "Looking for the thermometer"
                        s.alarm.ringing && s.alarm.reached -> "Target reached"
                        meat == null || !live -> "No signal"
                        s.goal == null -> "Tap the ring to set a target"
                        s.alarm.done -> "Target reached"
                        else -> "${degrees(s.goal - meat)}° to go"
                    },
                    // Read out what matters, not every change of the temperature.
                    if (!live || s.alarm.done) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                    size = size(15),
                )
            }
        }
        // On a small dial the target shrinks with it, so it still fits in the gap.
        val shrink = (maxWidth / 330.dp).coerceAtMost(1f)
        CompositionLocalProvider(LocalDensity provides Density(density.density * shrink, density.fontScale)) {
            Box(Modifier.align(Alignment.BottomCenter)) { target() }
        }
    }
}
