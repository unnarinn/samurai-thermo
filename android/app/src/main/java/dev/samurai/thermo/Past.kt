package dev.samurai.thermo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy")

/** Earlier cooks, newest first. A tap opens the graph of one. */
@Composable
fun PastCooks(load: suspend () -> List<List<Reading>>, close: () -> Unit) {
    BackHandler(onBack = close)
    var cooks by remember { mutableStateOf<List<List<Reading>>?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { cooks = load() }
    Column(
        Modifier.fillMaxSize().background(Look.page).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Words("Past cooks", Modifier.weight(1f), size = 22.sp, color = Look.ink, weight = FontWeight.SemiBold, align = TextAlign.Start)
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = close), Alignment.Center) {
                Image(Look.cross, "Close", Modifier.size(24.dp), colorFilter = ColorFilter.tint(Look.dim))
            }
        }
        if (cooks?.isEmpty() == true) Words("Cooks are listed here once they are over.", Modifier.padding(top = 40.dp))
        LazyColumn(Modifier.widthIn(max = 480.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cooks.orEmpty(), { it.first().time }) { c ->
                val start = c.first().time
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Look.surface).clickable(role = Role.Button) { open = start.takeIf { it != open } }.padding(16.dp, 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Words(DAY.format(Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault())), size = 16.sp, color = Look.ink, align = TextAlign.Start)
                            Words("${clockTime(start)}, ${lasted(c.last().time - start)}", align = TextAlign.Start)
                        }
                        Words("${degrees(highest(c))}°", size = 20.sp, color = Look.meat, weight = FontWeight.SemiBold)
                    }
                    if (open == start) Graph(c, null, null, Modifier.height(300.dp))
                }
            }
        }
    }
}
