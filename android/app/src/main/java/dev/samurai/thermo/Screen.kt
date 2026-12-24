package dev.samurai.thermo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

class Actions(
    val setGoal: (Double?) -> Unit = {},
    val stopAlarm: () -> Unit = {},
    val allow: () -> Unit = {},
    val turnOnBluetooth: () -> Unit = {},
    val openNinja: () -> Unit = {},
    val explain: (String) -> Unit = {},
)

/** Everything fits on one screen. When there is less room, the graph gets smaller first, then the dial. */
@Composable
fun Screen(s: CookState, silent: String?, canNotify: Boolean, actions: Actions) {
    val focus = LocalFocusManager.current
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Look.page).pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).padding(horizontal = 16.dp),
        Alignment.TopCenter,
    ) {
        val room = constraints.maxHeight
        val small = maxHeight < 660.dp
        Layout(
            {
                Dial(s, actions.setGoal) { Target(s, silent, actions) }
                Column(
                    Modifier.fillMaxWidth().heightIn(min = if (small) 100.dp else 120.dp).padding(vertical = if (small) 8.dp else 14.dp),
                    Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    if (s.alarm.ringing) Button("Stop alarm", Look.goal, Look.page, actions.stopAlarm)
                    Status(s, actions)
                    if (s.goal != null && !canNotify && s.radio != Radio.NoPermission) Notice(
                        "Notifications are off, so the alarm can't show on a locked phone.", false, "Allow", actions.allow)
                }
                if (s.points.isNotEmpty()) {
                    Stats(s)
                    Graph(s.points, s.goal)
                }
            },
            Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()),   // only moves if huge text can't fit at all
        ) { parts, limits ->
            val free = limits.copy(minHeight = 0)
            val top = 12.dp.roundToPx(); val gap = 16.dp.roundToPx()
            val status = parts[1].measure(free)
            var left = room - top - gap - status.height
            val stats = parts.getOrNull(2)?.measure(free)?.takeIf { left - it.height >= 200.dp.roundToPx() }
            left -= stats?.height ?: 0

            val leastGraph = 130.dp.roundToPx()
            val fullDial = minOf(limits.maxWidth, 420.dp.roundToPx()).let { (it / DIAL_SHAPE).toInt() }
            val withGraph = stats != null && left - gap - leastGraph >= 220.dp.roundToPx()
            val dialHeight = minOf(fullDial, if (withGraph) left - gap - leastGraph else left).coerceAtLeast(200.dp.roundToPx())
            val dial = parts[0].measure(Constraints.fixedWidth((dialHeight * DIAL_SHAPE).toInt()))
            val graph = if (!withGraph) null else
                parts[3].measure(Constraints.fixed(limits.maxWidth, minOf(left - gap - dial.height, 340.dp.roundToPx())))

            val height = top + dial.height + status.height + (stats?.height ?: 0) + (graph?.let { it.height + gap } ?: 0) + gap
            layout(limits.maxWidth, maxOf(height, room)) {
                var y = top
                dial.place((limits.maxWidth - dial.width) / 2, y); y += dial.height
                status.place(0, y); y += status.height
                stats?.place(0, y); y += (stats?.height ?: 0) + gap
                graph?.place(0, y)
            }
        }
    }
}

/** Under the dial: what's wrong if something is, otherwise when the food will be ready. */
@Composable
private fun Status(s: CookState, actions: Actions) {
    val last = s.latest
    when {
        s.radio == Radio.NoPermission -> Notice(
            "Samurai Thermo needs permission to find nearby devices, so it can hear the thermometer.", last != null, "Allow", actions.allow)
        s.radio == Radio.Off -> Notice("Bluetooth is off.", last != null, "Turn on", actions.turnOnBluetooth)
        s.radio == Radio.Failed -> Notice("Bluetooth isn't responding. Try turning it off and on again.", last != null)
        s.radio == Radio.NoProbe -> Notice("The base can't reach the probe. Move the base closer to the oven.", last != null)
        s.radio == Radio.Taken -> Notice(
            "The Ninja app is connected to the thermometer, so Samurai Thermo can't hear it. Force stop the Ninja app.", last != null, "Open", actions.openNinja)
        !s.alarm.stale && s.goal == null -> Words("Set a target temperature to see estimates")
        !s.alarm.stale -> s.ready?.let { r ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (r.label.isNotEmpty()) Words(r.label)
                Words(r.value, size = 24.sp, color = Look.ink, weight = FontWeight.SemiBold)
                if (r.detail.isNotEmpty()) Words(r.detail)
            }
        }
        last != null && s.goal != null -> Notice("Signal lost, last seen ${ago(s.now - last.time)}. Move your phone closer to the thermometer's base.", true)
        last != null -> Notice("No signal, last seen ${ago(s.now - last.time)}.", false)
        else -> Words("Take the probe out of its holder, keep the base near your phone and close the Ninja app.", Modifier.widthIn(max = 300.dp))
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
private fun Button(text: String, fill: Color, ink: Color, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(fill).clickable(role = Role.Button, onClick = onClick).padding(18.dp),
    Alignment.Center,
) { Words(text, size = 17.sp, color = ink, weight = FontWeight.SemiBold) }

@Composable
private fun Stats(s: CookState) {
    val last = s.latest ?: return
    val live = if (s.alarm.stale) Look.dim.copy(alpha = .6f) else Look.ink
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.Bottom) {
        Stat("Ambient", "${degrees(last.ambient)} °C", live, Modifier.weight(1f))
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Stat("Meat, per hour", s.perHour?.let { (if (it > 0) "+" else if (it < 0) "−" else "") + "${kotlin.math.abs(it)} °C" } ?: "–", live, Modifier.weight(1f))
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Stat("Last reading", ago(s.now - last.time), Look.ink, Modifier.weight(1f))
    }
}

@Composable
private fun Stat(name: String, value: String, color: Color, modifier: Modifier) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Words(name)
    Words(value, size = 20.sp, color = color, weight = FontWeight.SemiBold)
}

/** Sits in the gap at the bottom of the ring. */
@Composable
private fun Target(s: CookState, silent: String?, actions: Actions) {
    val goal = s.goal
    var editing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf<Double?>(null) }
    fun step(by: Int) {
        val from = typed.takeIf { editing } ?: goal ?: (60.0 - by)
        editing = false
        actions.setGoal((from + by).coerceIn(1.0, 100.0))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(Look.minus, "Lower target by 1 degree", Look.goal, 52.dp) { step(-1) }
        Column(Modifier.widthIn(min = 92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                if (goal != null) {
                    val waiting = s.alarm.stale && !s.alarm.watching && !s.alarm.ringing
                    val off = silent != null || s.alarm.stopped || waiting
                    val why = when {
                        silent != null -> silent
                        s.alarm.stopped -> "Alarm stopped"
                        waiting -> "The alarm starts once there is a signal"
                        else -> "Alarm set for ${goalText(goal)}°. It also rings if the signal is lost"
                    }
                    IconButton(if (off) Look.bellOff else Look.bell, why, if (off) Look.warn else Look.goal, 28.dp, 18.dp) { actions.explain(why) }
                }
                Words("Target")
                if (goal != null) IconButton(Look.cross, "Clear target", Look.dim, 28.dp, 18.dp) { editing = false; actions.setGoal(null) }
            }
            if (editing) GoalField(goal, { typed = it }) { value ->
                if (editing) { editing = false; if (value != null) actions.setGoal(value) }
            }
            else Words(
                if (goal == null) "–" else "${goalText(goal)}°",
                Modifier.clip(CircleShape).clickable(onClickLabel = "Type a target", role = Role.Button) { typed = null; editing = true }.padding(horizontal = 12.dp),
                size = 30.sp, color = if (goal == null) Look.dim else Look.goal, weight = FontWeight.SemiBold,
            )
        }
        IconButton(Look.plus, "Raise target by 1 degree", Look.goal, 52.dp) { step(1) }
    }
}

@Composable
private fun GoalField(goal: Double?, onTyped: (Double?) -> Unit, onDone: (Double?) -> Unit) {
    val start = goal?.let(::goalText) ?: ""
    var text by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    var focused by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun value() = text.text.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.0..100.0 }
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
        text, { if (it.text.length <= 4) { edited = edited || it.text != text.text; text = it; onTyped(value()) } },
        Modifier.width(92.dp).semantics { contentDescription = "Target in degrees" }.focusRequester(focus).onFocusChanged { if (it.isFocused) focused = true else if (focused) finish() },
        textStyle = TextStyle(color = Look.goal, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 40.sp),
        singleLine = true, cursorBrush = SolidColor(Look.goal),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun IconButton(icon: ImageVector, label: String, tint: Color, size: Dp, iconSize: Dp = 24.dp, onClick: () -> Unit) = Box(
    Modifier.size(size).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), Alignment.Center,
) { Image(icon, label, Modifier.size(iconSize), colorFilter = ColorFilter.tint(tint)) }
