package dev.samurai.thermo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

class Actions(
    val setGoal: (Double?) -> Unit = {},
    val stopAlarm: () -> Unit = {},
    val endCook: () -> Unit = {},
    val carryOn: () -> Unit = {},
    val setLimits: (Limits?) -> Unit = {},
    val allow: () -> Unit = {},
    val turnOnBluetooth: () -> Unit = {},
    val openNinja: () -> Unit = {},
    val past: suspend () -> List<List<Reading>> = { emptyList() },
    val explain: (String) -> Unit = {},
)

/** Everything fits on one screen. When there is less room, the graph gets smaller first, then the dial. */
@Composable
fun Screen(s: CookState, silent: String?, canNotify: Boolean, actions: Actions) {
    val focus = LocalFocusManager.current
    val picker = remember { Picker() }
    val up = animateFloatAsState(if (picker.held) 1f else 0f, spring(stiffness = 500f), label = "up")     // makes way for the wheel and the animals
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    if (page != null) return Column(Modifier.fillMaxSize().background(Look.page).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))) {
        if (s.alarm.ringing) {
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(700); ready = true }       // a tap in the first moment was meant for what was here before
            Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Words(ringing(s), size = 16.sp, color = Look.ink, weight = FontWeight.SemiBold)
                Button("Stop alarm", Look.goal, Look.page) { if (ready) actions.stopAlarm() }
            }
        }
        if (page == "past") PastCooks(actions.past) { page = null } else SettingsScreen(s.alarm.ringing) { page = null }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Look.page).pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).padding(horizontal = 16.dp),
        Alignment.TopCenter,
    ) {
        val room = constraints.maxHeight
        val small = maxHeight < 660.dp
        Layout(
            {
                Box { if (picker.held) Foods(picker) }
                Dial(s, actions.setGoal, picker) { Target(s, silent, actions, picker) { up.value } }
                Column(
                    Modifier.fillMaxWidth().heightIn(min = if (small) 88.dp else 100.dp).padding(top = 4.dp, bottom = if (small) 8.dp else 16.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
                ) {
                    if (s.alarm.ringing) Button("Stop alarm", Look.goal, Look.page, actions.stopAlarm)
                    Status(s, actions)
                    if (s.goal != null && !s.alarm.finished && silent != null) Notice("$silent.", true)
                    if (s.goal == null) Words("Past cooks", Modifier.clip(CircleShape).clickable(role = Role.Button) { focus.clearFocus(); page = "past" }.padding(20.dp, 10.dp),
                        size = 15.sp, color = Look.goal, weight = FontWeight.SemiBold)
                    if (s.goal != null && !canNotify && s.radio != Radio.NoPermission) Notice(
                        "Notifications are off, so the alarm can't show on a locked phone.", false, "Allow", actions.allow)
                }
                if (s.points.isNotEmpty()) {
                    Stats(s, actions)
                    Graph(s.points, s.goal, s.ready?.ahead)
                }
            },
            Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()),   // only moves if huge text can't fit at all
        ) { parts, limits ->
            val free = limits.copy(minHeight = 0)
            val top = 12.dp.roundToPx(); val gap = 16.dp.roundToPx()
            val status = parts[2].measure(free)
            var left = room - top - gap - status.height
            val stats = parts.getOrNull(3)?.measure(free)?.takeIf { left - it.height >= 200.dp.roundToPx() }
            left -= stats?.height ?: 0

            val leastGraph = (130.dp * fontScale).roundToPx()      // its numbers grow with the text
            val fullDial = minOf(limits.maxWidth, 420.dp.roundToPx()).let { (it / DIAL_SHAPE).toInt() }
            val withGraph = stats != null && left - gap - leastGraph >= 220.dp.roundToPx()
            val dialHeight = minOf(fullDial, if (withGraph) left - gap - leastGraph else left).coerceAtLeast(200.dp.roundToPx())
            val dial = parts[1].measure(Constraints.fixedWidth((dialHeight * DIAL_SHAPE).toInt()))
            val graph = if (!withGraph) null else
                parts[4].measure(Constraints.fixed(limits.maxWidth, minOf(left - gap - dial.height, 340.dp.roundToPx())))

            val height = top + dial.height + status.height + (stats?.height ?: 0) + (graph?.let { it.height + gap } ?: 0) + gap
            val foods = parts[0].measure(Constraints.fixed(limits.maxWidth, (room - top - dial.height).coerceAtLeast(0)))
            layout(limits.maxWidth, maxOf(height, room)) {
                var y = top
                foods.placeWithLayer(0, y + dial.height) { alpha = up.value }
                dial.place((limits.maxWidth - dial.width) / 2, y); y += dial.height
                fun Placeable.below(y: Int) = placeWithLayer(0, y) { alpha = 1 - up.value.coerceIn(0f, 1f) }
                status.below(y); y += status.height
                stats?.below(y); y += (stats?.height ?: 0) + gap
                graph?.below(y)
            }
        }
        IconButton(Look.gear, "Settings", Look.dim, 48.dp, modifier = Modifier.align(Alignment.TopEnd).offset(x = 12.dp).graphicsLayer { alpha = 1 - up.value.coerceIn(0f, 1f) }, enabled = !picker.held) {
            focus.clearFocus(); page = "settings"
        }
    }
}

/** Under the dial: what's wrong if something is, otherwise when the food will be ready. */
@Composable
private fun Status(s: CookState, actions: Actions) {
    val last = s.latest
    val focus = LocalFocusManager.current
    val endCook = { focus.clearFocus(); actions.endCook() }     // a half typed target must not come back after it
    when {
        s.alarm.why == Why.Over -> Notice("Still in the heat, and ${apart(last!!.meat - s.goal!!)}° over your target.", true)
        s.alarm.why == Why.Heat -> Notice("${trouble(s)}. Your limits are ${whole(s.alarm.limits!!.low)}° to ${whole(s.alarm.limits.high)}°.", true)
        s.radio == Radio.NoPermission -> Notice(
            "Samurai Thermo needs permission to find nearby devices, so it can hear the thermometer.", last != null, "Allow", actions.allow)
        s.radio == Radio.Off -> Notice("Bluetooth is off.", last != null, "Turn on", actions.turnOnBluetooth)
        s.radio == Radio.Failed -> Notice("Bluetooth isn't responding. Try turning it off and on again.", last != null)
        s.radio == Radio.NoProbe && s.alarm.stale -> Notice(
            "The base lost the probe${last?.let { ", last seen ${ago(s.now - it.time)}" } ?: ""}. Move the base closer to the meat.", last != null,
            "End cook".takeIf { s.goal != null }, endCook)
        s.radio == Radio.Linking && s.alarm.stale -> Words("The base is connecting to the probe")
        s.radio == Radio.Taken -> Notice(
            "The Ninja app is connected to the thermometer, so Samurai Thermo can't hear it. Force stop the Ninja app.", last != null, "Settings", actions.openNinja)
        s.alarm.under -> Notice("This spot is ${apart(s.goal!! - last!!.meat)}° under your target.", false, "Carry on", actions.carryOn)
        s.alarm.finished && !s.alarm.stale && s.peak != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Words(after(s), size = 28.sp, color = Look.ink, weight = FontWeight.SemiBold)
            val since = s.now - s.peak.time
            Words("It got to ${degrees(s.peak.meat)}°" + (if (since < 90_000) "" else " ${ago(since)}") + when {
                s.note == Note.Rested -> ""
                s.goal!! >= Alarm.TENDER -> ". Best sliced at around ${whole(Alarm.SLICE)}°"
                s.goal >= 62.5 -> ". Check another thick part too"      // one spot can be done long before the rest
                else -> ""
            })
        }
        !s.alarm.stale -> {
            s.ready?.let { r ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (r.label.isNotEmpty()) Words(r.label)
                    Words(r.value, size = 28.sp, color = Look.ink, weight = FontWeight.SemiBold)
                    if (r.detail.isNotEmpty()) Words(r.detail)
                    if (s.note == Note.Stalled) Words(noteText(s.note, s).run { "$first. $second" }, Modifier.widthIn(max = 340.dp).padding(top = 6.dp))
                }
            }
            if (s.note == Note.Stuck) Limits.around(last!!.ambient, s.now).let { new ->
                Notice(noteText(s.note, s).run { "$first. $second" }, false, "Use ${whole(new.low)}–${whole(new.high)}°") { actions.setLimits(new) }
            }
        }
        last != null && s.goal != null && !s.alarm.finished -> Notice(
            "Signal lost, last seen ${ago(s.now - last.time)}. Move your phone closer to the base." +
                if (s.now - last.time > 5 * 60_000) " If that doesn't help, press the button on the base: red or no light means its battery is low." else "", true, "End cook", endCook)
        last != null -> Notice("No signal, last seen ${ago(s.now - last.time)}.", false)
        else -> Words("Take the probe out of the base, keep the base near your phone and force stop the Ninja app. " +
            "Push the probe in past its line, with the tip in the middle of the thickest part.", Modifier.widthIn(max = 320.dp))
    }
}

@Composable
private fun Notice(text: String, urgent: Boolean, button: String? = null, onClick: () -> Unit = {}) {
    val shape = RoundedCornerShape(16.dp)
    val tint = if (urgent) Look.bad else Look.goal
    Row(
        Modifier.fillMaxWidth().background(tint.copy(alpha = if (urgent) .22f else .10f), shape)
            .border(1.dp, tint.copy(alpha = if (urgent) .8f else .25f), shape).padding(16.dp, 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Words(text, Modifier.weight(1f), size = 15.sp, color = Look.ink, align = TextAlign.Start)
        if (button != null) Box(
            Modifier.clip(CircleShape).background(Look.goal).clickable(role = Role.Button, onClick = onClick).padding(18.dp, 10.dp),
        ) { Words(button, size = 15.sp, color = Look.page, weight = FontWeight.SemiBold) }
    }
}

@Composable
fun Button(text: String, fill: Color, ink: Color, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(fill).clickable(role = Role.Button, onClick = onClick).padding(18.dp),
    Alignment.Center,
) { Words(text, size = 17.sp, color = ink, weight = FontWeight.SemiBold) }

@Composable
private fun Stats(s: CookState, actions: Actions) {
    val last = s.latest ?: return
    var setting by remember { mutableStateOf(false) }
    if (setting) LimitsDialog(s, actions) { setting = false }
    val live = if (s.alarm.stale) Look.old else Look.ink
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.Bottom) {
        // Limits belong to a cook, and a cook has a target.
        val bell = if (s.goal == null || s.alarm.reached) null else if (s.alarm.limits != null) Look.goal else Look.dim
        Stat("Ambient", "${degrees(last.ambient)} $unit", live, Modifier.weight(1f).then(if (bell == null) Modifier else
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Set limits", role = Role.Button) { setting = true }), bell)
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.grid))
        Stat("Meat, per hour", s.perHour?.let { (if (it > 0) "+" else if (it < 0) "−" else "") + "${Math.round(abs(it) * if (Settings.fahrenheit) 1.8 else 1.0)} $unit" } ?: "–", live, Modifier.weight(1f))
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.grid))
        Stat("Last reading", ago(s.now - last.time), Look.ink, Modifier.weight(1f))
    }
}

@Composable
private fun Stat(name: String, value: String, color: Color, modifier: Modifier, bell: Color? = null) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Words(name)
        if (bell != null) Image(if (bell == Look.goal) Look.bell else Look.bellOff, if (bell == Look.goal) "Limits are set" else "No limits set", Modifier.padding(start = 4.dp).size(15.dp), colorFilter = ColorFilter.tint(bell))
    }
    Words(value, size = 20.sp, color = color, weight = FontWeight.SemiBold)
}

@Composable
private fun LimitsDialog(s: CookState, actions: Actions, close: () -> Unit) = Dialog(close) {
    val start = remember { s.alarm.limits ?: Limits.suggested(s.points, s.now) }
    var low by remember { mutableStateOf(start.low) }
    var high by remember { mutableStateOf(start.high) }
    Column(Modifier.widthIn(max = 360.dp).background(Look.page, RoundedCornerShape(24.dp)).padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Words("Ambient limits", size = 20.sp, color = Look.ink, weight = FontWeight.SemiBold)
        Limit("Ring above", high) { high = it.coerceIn(low + 5, 350.0) }
        Limit("Ring below", low) { low = it.coerceIn(30.0, high - 5) }
        Words("While it heats up, it rings only if ambient falls. The sensor sits against the meat, so it reads lower than the oven.")
        Button(if (s.alarm.limits == null) "Turn on" else "Save", Look.goal, Look.page) { actions.setLimits(Limits(low, high, s.now)); close() }
        if (s.alarm.limits != null) Words("Turn off", Modifier.clip(CircleShape).clickable(role = Role.Button) { actions.setLimits(null); close() }.padding(24.dp, 10.dp), size = 16.sp, color = Look.goal, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Limit(name: String, value: Double, onChange: (Double) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Words(name, Modifier.weight(1f), size = 16.sp, align = TextAlign.Start)
    Stepper(Look.minus, "$name: 1 degree lower") { onChange(step(value, -it)) }
    Words("${whole(value)}°", Modifier.width(76.dp), size = 26.sp, color = Look.goal, weight = FontWeight.SemiBold)
    Stepper(Look.plus, "$name: 1 degree higher") { onChange(step(value, it)) }
}

/** One degree at a time, or five while it's held. */
@Composable
fun Stepper(icon: ImageVector, label: String, size: Dp = 48.dp, onStep: (Int) -> Unit) {
    val step by rememberUpdatedState(onStep)
    val touch = remember { MutableInteractionSource() }
    val held by touch.collectIsPressedAsState()
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(held) { if (held) { repeated = false; delay(400); while (true) { repeated = true; step(5); delay(120) } } }
    Box(Modifier.size(size).clip(CircleShape).clickable(touch, LocalIndication.current, role = Role.Button) { if (!repeated) step(1) }, Alignment.Center) {
        Image(icon, label, Modifier.size(size / 2), colorFilter = ColorFilter.tint(Look.goal))
    }
}

@Composable
fun Ask(title: String, text: String, yes: String, no: String, close: () -> Unit, onYes: () -> Unit) = Dialog(close) {
    Column(Modifier.widthIn(max = 360.dp).background(Look.page, RoundedCornerShape(24.dp)).padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Words(title, size = 20.sp, color = Look.ink, weight = FontWeight.SemiBold)
        Words(text, size = 15.sp)
        Button(yes, Look.goal, Look.page) { close(); onYes() }
        Words(no, Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = close).padding(24.dp, 10.dp), size = 16.sp, color = Look.goal, weight = FontWeight.SemiBold)
    }
}

/** Sits in the gap at the bottom of the ring. */
@Composable
private fun Target(s: CookState, silent: String?, actions: Actions, picker: Picker, up: () -> Float) {
    val goal = s.goal
    val held = picker.held
    var editing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf<Double?>(null) }
    var ending by remember { mutableStateOf(false) }
    if (ending && goal != null) Ask("End cook?",
        "This clears the graph and turns off the alarm." + if (CookFiles.isCook(s.points)) " You can still see the cook under Past cooks." else "", "End cook", "Keep going", { ending = false }, actions.endCook)
    LaunchedEffect(goal == null, s.alarm.ringing) { ending = false }     // it must not cover the Stop button, or ask about the next cook
    fun nudge(by: Int) {
        val from = typed.takeIf { editing } ?: goal
        editing = false
        actions.setGoal(if (from == null) FIRST else next(from, by).coerceIn(1.0, 100.0))
    }
    val rest = Modifier.graphicsLayer { alpha = (1 - 2 * up()).coerceIn(0f, 1f) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(rest.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            if (goal != null) {
                val waiting = s.alarm.stale && !s.alarm.watching && !s.alarm.ringing
                val off = silent != null || s.alarm.stopped || waiting
                val why = when {
                    silent != null -> silent
                    s.alarm.stopped -> "Alarm stopped"
                    waiting -> "The alarm starts once there is a signal"
                    else -> "Alarm set for ${goalText(goal)}°. It also rings if the signal is lost"
                }
                IconButton(if (off) Look.bellOff else Look.bell, why, if (off) Look.warn else Look.goal, 28.dp, 18.dp, enabled = !held) { actions.explain(why) }
            }
            Words("Target")
            if (goal != null) IconButton(Look.cross, "End cook", Look.dim, 28.dp, 18.dp, enabled = !held) { editing = false; ending = true }
        }
        // Close around the number: further out they would touch the ends of the ring.
        val wide = with(LocalDensity.current) { 30.sp.toDp() * if (Settings.fahrenheit) 2.8f else 2.3f }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(Look.minus, "Lower target by 1 degree", Look.goal, 48.dp, modifier = rest, enabled = !held) { nudge(-1) }
            if (editing) GoalField(goal, wide, { typed = it }) { value ->
                if (editing) { editing = false; if (value != null) actions.setGoal(value) }
            }
            else Goal(goal, wide, up, picker, { typed = null; editing = true }) { actions.setGoal(it) }
            IconButton(Look.plus, "Raise target by 1 degree", Look.goal, 48.dp, modifier = rest, enabled = !held) { nudge(1) }
        }
    }
}

/**
 * The target. Tap to type it. Hold it and a wheel comes up under the finger: slide right for more, left for less.
 * Or drag down, to the animals.
 */
@Composable
private fun Goal(goal: Double?, wide: Dp, up: () -> Float, picker: Picker, onType: () -> Unit, onGoal: (Double) -> Unit) {
    val current by rememberUpdatedState(goal)
    val type by rememberUpdatedState(onType)
    val set by rememberUpdatedState(onGoal)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    var turned by remember { mutableFloatStateOf(0f) }
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val swell by animateFloatAsState(if (pressed) 1f else 0f, tween(HOLD.toInt()), label = "swell")
    val shown = picker.goal ?: goal ?: if (picker.held && !picker.away) FIRST else null
    DisposableEffect(Unit) { onDispose { picker.end() } }

    Box(
        Modifier.widthIn(min = wide).heightIn(min = 48.dp).onGloballyPositioned { place = it }
            .semantics(mergeDescendants = true) { role = Role.Button; onClick("Type a target") { type(); true } }
            .onKeyEvent { (it.key == Key.Enter || it.key == Key.DirectionCenter).also { ok -> if (ok && it.type == KeyEventType.KeyUp) type() } }.focusable()
            .drawBehind { if (up() > .01f && !picker.away) wheel(turned, up().coerceIn(0f, 1f)) }
            .pointerInput(Unit) {
                val notch = NOTCH.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pressed = true
                    try {
                        var tapped = false; var left = false
                        withTimeoutOrNull(HOLD) {
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                val move = (c ?: down).position - down.position
                                if (c == null || c.isConsumed) left = true
                                else if (c.changedToUp()) { c.consume(); tapped = true }
                                else if (-move.y > viewConfiguration.touchSlop && -move.y > abs(move.x)) left = true
                                else if (move.getDistance() <= viewConfiguration.touchSlop) continue
                                break
                            }
                        }
                        if (tapped) type()
                        if (tapped || left) return@awaitEachGesture

                        picker.start()
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        val before = current
                        var value = before ?: FIRST
                        var carried = 0f
                        turned = 0f
                        val lifted = drag(down.id) { change ->
                            val x = change.positionChange().x
                            change.consume()
                            if (change.id != down.id) return@drag      // a second finger
                            val last = picker.words
                            if (place?.let { picker.point(it, change.position, density) } == true) {
                                picker.goal = step(picker.picked!!.goal)
                                if (picker.words != last) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                return@drag
                            }
                            if (picker.away) { picker.goal = null; return@drag }
                            if (if (x > 0) value >= 100 else value <= 1) { carried = 0f; return@drag }   // it stops at the ends
                            carried += x; turned += x
                            val notches = (carried / notch).toInt()
                            if (notches == 0) return@drag
                            carried -= notches * notch
                            value = next(value, notches).coerceIn(1.0, 100.0)
                            picker.goal = value.takeIf { it != before }
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        }
                        if (!lifted || (before != null && current == null && picker.food == null)) return@awaitEachGesture     // taken over by the phone, or cleared meanwhile
                        val chosen = picker.goal
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (chosen != null) set(chosen)
                        // A slow tap is still a tap.
                        else if (up != null && (up.position - down.position).getDistance() < viewConfiguration.touchSlop && up.uptimeMillis - down.uptimeMillis < SLOW_TAP) type()
                    } finally { pressed = false; picker.end() }
                }
            },
        Alignment.Center,
    ) {
        Words(
            shown?.let { "${goalText(it)}°" } ?: "–",
            Modifier.graphicsLayer {     // above the finger while it's held
                translationY = -40.dp.toPx() * up()
                scaleX = 1 + .06f * swell + .2f * up(); scaleY = scaleX
            },
            size = 30.sp, color = if (shown == null) Look.dim else Look.goal, weight = FontWeight.SemiBold,
        )
    }
}

private const val FIRST = 60.0      // where the wheel starts when there is no target
private const val HOLD = 220L       // milliseconds
private const val SLOW_TAP = 500L
private val NOTCH = 10.dp           // one degree

/** Fine marks on a wheel seen from the front, turned by [turn] and fading out at both sides. */
private fun DrawScope.wheel(turn: Float, open: Float) {
    val radius = 112.dp.toPx(); val notch = NOTCH.toPx()
    val most = (radius * PI.toFloat() / 2 / notch).toInt()
    val tall = 7.dp.toPx()
    for (i in -most..most) {
        val angle = (i * notch + turn % notch) / radius
        val near = cos(angle)
        if (near <= 0) continue
        val x = center.x + sin(angle) * radius * (.85f + .15f * open)
        drawLine(Look.dim.copy(alpha = .75f * near * near * open), Offset(x, center.y - tall), Offset(x, center.y + tall), 1.2.dp.toPx(), StrokeCap.Round)
    }
    drawLine(Look.goal.copy(alpha = open), Offset(center.x, center.y - 1.6f * tall), Offset(center.x, center.y + 1.6f * tall), 2.dp.toPx(), StrokeCap.Round)
}

@Composable
private fun GoalField(goal: Double?, wide: Dp, onTyped: (Double?) -> Unit, onDone: (Double?) -> Unit) {
    val start = goal?.let(::goalText) ?: ""
    var text by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    var focused by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun value() = text.text.replace(',', '.').toDoubleOrNull()?.let { inside(Math.round(it * 10) / 10.0) }?.takeIf { it in 1.0..100.0 }
    var edited by remember { mutableStateOf(false) }
    fun finish(value: Double? = if (edited) value() else null) {
        if (finished) return
        finished = true
        onDone(value)
    }
    // Setting the target another way while typing wins.
    val before = remember { goal }
    LaunchedEffect(goal) { if (goal != before && goal != null) finish(null) }
    // Closing the keyboard means done, however it was closed.
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var keyboardSeen by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard) { if (keyboard) keyboardSeen = true else if (keyboardSeen) { delay(300); finish() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { finish() }   // the phone was locked, or the app left
    BasicTextField(
        text, { if (it.text.length <= 5) { edited = edited || it.text != text.text; text = it; onTyped(value()) } },
        Modifier.width(wide).semantics { contentDescription = "Target in degrees" }.focusRequester(focus).onFocusChanged { if (it.isFocused) focused = true else if (focused) finish() },
        textStyle = Look.type.copy(color = Look.goal, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 40.sp),
        singleLine = true, cursorBrush = SolidColor(Look.goal),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
fun IconButton(icon: ImageVector, label: String, tint: Color, size: Dp, iconSize: Dp = 24.dp, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.size(size).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick), Alignment.Center,
) { Image(icon, label, Modifier.size(iconSize), colorFilter = ColorFilter.tint(tint)) }
