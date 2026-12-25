package dev.samurai.thermo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

/** A screen over the main one. */
@Composable
fun Page(title: String, close: () -> Unit, corner: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = close)
    val focus = LocalFocusManager.current
    Column(
        Modifier.fillMaxSize().background(Look.page).pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.ime)).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Look.back, "Back", Look.ink, 48.dp, modifier = Modifier.offset(x = (-12).dp), onClick = close)
            Words(title, Modifier.weight(1f).offset(x = (-8).dp), size = 22.sp, color = Look.ink, weight = FontWeight.SemiBold, align = TextAlign.Start, lines = 1)
            corner()
        }
        content()
    }
}

@Composable
private fun Scrolls(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Look.surface), content = content)

@Composable
private fun Heading(text: String) = Words(text, Modifier.fillMaxWidth().padding(start = 16.dp, top = 26.dp, bottom = 8.dp), size = 15.sp, align = TextAlign.Start)

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Look.grid))

@Composable
private fun Add(text: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Box(Modifier.width(32.dp), Alignment.Center) { Image(Look.plus, null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(Look.goal)) }
    Words(text, size = 16.sp, color = Look.goal, weight = FontWeight.SemiBold)
}

/** For what can't be undone: asks for a second tap. */
@Composable
private fun Twice(text: String, onClick: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(4000); sure = false } }
    Words(if (sure) "Tap again: $text" else text, Modifier.padding(top = 16.dp).clip(CircleShape).clickable(role = Role.Button) { if (sure) onClick() else sure = true }.padding(20.dp, 12.dp),
        size = 15.sp, color = if (sure) Look.bad else Look.dim, weight = FontWeight.SemiBold)
}

@Composable
fun SettingsScreen(ringing: Boolean, close: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    var new by remember { mutableStateOf(false) }
    val foods = Settings.foods
    open?.takeIf { it in foods.indices }?.let { return EditFood(it, new, ringing) { open = null; new = false } }
    Page("Settings", close) {
        Scrolls {
            Heading("Temperature")
            Card {
                Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words("Show degrees in", Modifier.weight(1f), size = 16.sp, color = Look.ink, align = TextAlign.Start)
                    Row(Modifier.clip(CircleShape).background(Look.page).padding(4.dp)) {
                        for ((name, f) in listOf("°C" to false, "°F" to true)) {
                            val on = Settings.fahrenheit == f
                            Box(Modifier.clip(CircleShape).background(if (on) Look.goal else Color.Transparent).clickable(role = Role.RadioButton) { Settings.use(f) }
                                .semantics { selected = on }.size(58.dp, 40.dp), Alignment.Center) {
                                Words(name, size = 16.sp, color = if (on) Look.page else Look.ink, weight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            Heading("What you cook")
            Card {
                Order(foods, { open = it }) { from, to -> Settings.keep(foods.toMutableList().apply { add(to, removeAt(from)) }) }
                if (foods.size < MOST) {
                    Add("New category") { Settings.keep(foods + Food("", "steak", listOf(Way("", 60.0)))); new = true; open = foods.size }
                }
            }
            Words("Hold the target on the main screen and drag down to pick one. They come in this order.", Modifier.fillMaxWidth().padding(16.dp, 10.dp), align = TextAlign.Start)
            if (foods != FOODS) Twice("Bring back the original list") { Settings.keep(FOODS) }
        }
    }
}

/** The foods, each with a handle to drag it to another place. They only change places once it is let go. */
@Composable
private fun Order(foods: List<Food>, open: (Int) -> Unit, move: (Int, Int) -> Unit) {
    var from by remember(foods) { mutableStateOf<Int?>(null) }
    var to by remember(foods) { mutableIntStateOf(0) }
    var by by remember(foods) { mutableFloatStateOf(0f) }
    val heights = remember(foods) { IntArray(foods.size) }
    val haptics = LocalHapticFeedback.current
    foods.forEachIndexed { i, f ->
        val held = from == i
        val shift by animateFloatAsState(from?.let { if (i in it + 1..to) -heights[it].toFloat() else if (i in to..<it) heights[it].toFloat() else 0f } ?: 0f, label = "place")
        Column(
            Modifier.zIndex(if (held) 1f else 0f).onSizeChanged { heights[i] = it.height }
                .graphicsLayer { translationY = if (from == null) 0f else if (held) by.coerceIn(-heights.take(i).sum().toFloat(), heights.drop(i + 1).sum().toFloat()) else shift; shadowElevation = if (held) 8.dp.toPx() else 0f }.background(Look.surface),
        ) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(i) }.semantics {
                customActions = listOfNotNull(
                    CustomAccessibilityAction("Move up") { move(i, i - 1); true }.takeIf { i > 0 },
                    CustomAccessibilityAction("Move down") { move(i, i + 1); true }.takeIf { i < foods.lastIndex },
                )
            }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(f.symbol.image, null, Modifier.size(32.dp), colorFilter = ColorFilter.tint(Look.ink))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Words(f.title, size = 16.sp, color = Look.ink, weight = FontWeight.SemiBold, align = TextAlign.Start, lines = 1)
                    Words(when (f.ways.size) {
                        0 -> "No temperatures"
                        1 -> "${whole(f.ways[0].goal)}°"
                        else -> "${whole(f.ways.minOf { it.goal })}° to ${whole(f.ways.maxOf { it.goal })}°"
                    }, align = TextAlign.Start)
                }
                Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) { for (w in f.ways) Dot(f, w, Modifier.size(18.dp)) }
                Box(Modifier.size(52.dp, 40.dp).pointerInput(foods, i) {
                    fun mine() = from == i       // not a second finger on another one
                    detectVerticalDragGestures({ if (from == null) { from = i; to = i; by = 0f } }, { if (mine()) { if (to != i) move(i, to); from = null } }, { if (mine()) from = null }) { change, y ->
                        change.consume()
                        if (!mine()) return@detectVerticalDragGestures
                        by += y
                        // It goes where its middle is.
                        val middle = heights.take(i).sum() + heights[i] / 2 + by
                        val new = foods.indices.lastOrNull { n -> middle > heights.take(n).sum() } ?: 0
                        if (new != to) { to = new; haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
                    }
                }, Alignment.Center) { Image(Look.handle, null, Modifier.size(22.dp), colorFilter = ColorFilter.tint(Look.dim)) }
            }
            if (i < foods.lastIndex || foods.size < MOST) Line()
        }
    }
}

@Composable
private fun EditFood(index: Int, new: Boolean, ringing: Boolean, close: () -> Unit) {
    val food = Settings.foods.getOrNull(index) ?: return
    val focus = LocalFocusManager.current
    var coloring by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf(-1) }     // its label comes next
    fun change(to: (Food) -> Food) = Settings.keep(Settings.foods.mapIndexed { i, f -> if (i == index) to(f) else f })
    fun way(i: Int, to: (Way) -> Way) = change { f -> f.copy(ways = f.ways.mapIndexed { n, w -> if (n == i) to(w) else w }) }
    fun delete() { Settings.keep(Settings.foods.filterIndexed { i, _ -> i != index }); close() }
    DisposableEffect(Unit) { onDispose { change(Food::sorted) } }      // not before, so nothing moves under the finger
    LaunchedEffect(ringing) { if (ringing) { coloring = null; deleting = false } }       // nothing may cover the Stop button
    coloring?.let { i -> food.ways.getOrNull(i)?.let { w -> Colors(food, w, { c -> way(i) { it.copy(color = c) } }) { coloring = null } } }
    if (deleting) Ask("Delete ${food.title}?", "Its temperatures go with it.", "Delete", "Keep it", { deleting = false }, ::delete)
    Page(food.title, close, { IconButton(Look.trash, "Delete ${food.title}", Look.bad, 48.dp, 22.dp, Modifier.offset(x = 10.dp)) { focus.clearFocus(); deleting = true } }) {
        Scrolls {
            Heading("Name")
            Card {
                Field(food.name, "Name", food.symbol.name, Look.type.copy(color = Look.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold), Modifier.fillMaxWidth().padding(16.dp, 16.dp), start = new) { change { f -> f.copy(name = it) } }
                Line()
                Column(Modifier.padding(12.dp, 10.dp)) {
                    for (row in SYMBOLS.entries.chunked(8)) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        for ((key, symbol) in row) {
                            val on = symbol === food.symbol
                            Box(Modifier.weight(1f).height(44.dp).clip(CircleShape).clickable(role = Role.RadioButton) { change { f -> f.copy(icon = key) } }.semantics { selected = on; contentDescription = symbol.name }, Alignment.Center) {
                                Box(Modifier.size(38.dp).background(if (on) Look.goal else Color.Transparent, CircleShape), Alignment.Center) {
                                    Image(symbol.image, null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(if (on) Look.page else Look.ink))
                                }
                            }
                        }
                    }
                }
            }
            Heading("Temperatures")
            Card {
                food.ways.forEachIndexed { i, w ->
                    if (i > 0) Line()
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Change the color") { focus.clearFocus(); coloring = i }.semantics { contentDescription = "Color" }, Alignment.Center) {
                            Dot(food, w, Modifier.size(24.dp))
                        }
                        Field(w.name, "Label", "Label", Look.type.copy(color = Look.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium), Modifier.weight(1f).padding(start = 4.dp, end = 12.dp), start = i == added) { t -> way(i) { it.copy(name = t) } }
                        fun by(n: Int) { focus.clearFocus(); way(i) { it.copy(goal = step(it.goal, n).coerceIn(1.0, 100.0)) } }
                        Stepper(Look.minus, "1 degree lower", 40.dp) { by(-it) }
                        var before by remember { mutableDoubleStateOf(w.goal) }      // comes back if what is typed is no temperature
                        Field(whole(w.goal), "Degrees", "", Look.type.copy(color = Look.goal, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                            Modifier.width(with(LocalDensity.current) { 42.sp.toDp() }).onFocusChanged { if (it.isFocused) before = w.goal }, number = true) { t ->
                            way(i) { it.copy(goal = t.toDoubleOrNull()?.let(::inside)?.takeIf { c -> c in 1.0..100.0 } ?: before) }
                        }
                        Stepper(Look.plus, "1 degree higher", 40.dp) { by(it) }
                        IconButton(Look.cross, "Remove", Look.dim, 40.dp, 18.dp) { focus.clearFocus(); added = -1; change { f -> f.copy(ways = f.ways.filterIndexed { n, _ -> n != i }, usual = if (f.usual > i) f.usual - 1 else f.usual) } }
                    }
                }
                if (food.ways.size < MOST) {
                    if (food.ways.isNotEmpty()) Line()
                    Add("Add a temperature") { focus.clearFocus(); added = food.ways.size; change { f -> f.copy(ways = f.ways + Way("", step((f.ways.lastOrNull()?.goal ?: 55.0) + 5).coerceAtMost(100.0))) } }
                }
            }
            Words("Tap a circle to change its color.", Modifier.fillMaxWidth().padding(16.dp, 10.dp), align = TextAlign.Start)
        }
    }
}

private val HUES = listOf("Red" to 355f, "Salmon" to 14f, "Brown" to 26f, "Gold" to 44f, "Pink" to 335f, "Green" to 120f, "Blue" to 210f, "Gray" to null)
private val SHADES = listOf(.86f, .72f, .57f, .43f, .28f)

/** The colors to choose from. */
@Composable
private fun Colors(food: Food, way: Way, choose: (Int?) -> Unit, close: () -> Unit) = Dialog(close) {
    Column(Modifier.widthIn(max = 380.dp).background(Look.page, RoundedCornerShape(24.dp)).padding(14.dp, 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Words(listOf(food.title, way.name).filter { it.isNotBlank() }.joinToString(", "), Modifier.padding(bottom = 12.dp), size = 20.sp, color = Look.ink, weight = FontWeight.SemiBold, lines = 1)
        SHADES.forEachIndexed { n, light ->
            Row(Modifier.fillMaxWidth()) {
                for ((name, hue) in HUES) {
                    val color = Color.hsl(hue ?: 0f, if (hue == null) 0f else .62f, light).toArgb()
                    val on = way.color == color
                    Box(Modifier.weight(1f).height(44.dp).clip(CircleShape).clickable(role = Role.RadioButton) { choose(color); close() }
                        .semantics { selected = on; contentDescription = "$name, shade ${n + 1}" }, Alignment.Center) {
                        if (on) Box(Modifier.size(38.dp).border(2.5.dp, Look.goal, CircleShape))
                        Dot(Color(color), Modifier.size(28.dp))
                    }
                }
            }
        }
        val on = way.color == null
        Row(
            Modifier.padding(top = 14.dp).clip(CircleShape).background(if (on) Look.goal else Look.surface).clickable(role = Role.RadioButton) { choose(null); close() }.semantics { selected = on }.padding(18.dp, 12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Dot(food, way.copy(color = null), Modifier.size(24.dp))
            Words("Follow the temperature", size = 15.sp, color = if (on) Look.page else Look.ink, weight = FontWeight.SemiBold)
        }
    }
}

/** Text that is changed where it stands. */
@Composable
private fun Field(value: String, label: String, hint: String, style: TextStyle, modifier: Modifier, number: Boolean = false, start: Boolean = false, onChange: (String) -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue(value)) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value, focused) { if (!focused) text = TextFieldValue(value) }
    LaunchedEffect(focused) { if (focused && number) text = text.copy(selection = TextRange(0, text.text.length)) }
    val focus = LocalFocusManager.current
    val here = remember { FocusRequester() }
    LaunchedEffect(start) { if (start) here.requestFocus() }
    BasicTextField(
        text, { new -> val t = new.copy(if (number) new.text.filter(Char::isDigit).take(3) else new.text.replace("\n", "").take(20)); if (t.text != text.text) onChange(t.text); text = t },
        modifier.focusRequester(here).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        textStyle = style, singleLine = number, maxLines = if (number) 1 else 2, cursorBrush = SolidColor(Look.goal),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = if (number) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { inner -> Box { if (text.text.isEmpty()) Words(hint, size = style.fontSize, align = TextAlign.Start, lines = 1); inner() } },
    )
}
