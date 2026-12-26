package dev.samurai.thermo

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Taken: another app is connected to the thermometer, which silences its broadcast.
 * NoProbe: the base is heard, but it lost the probe.
 * Linking: the base just woke up or was just heard again, and is getting hold of the probe.
 */
enum class Radio { NoPermission, Off, On, Failed, Taken, NoProbe, Linking }

/** What the forecast has to say, ready to show. */
data class Ready(val label: String, val value: String, val detail: String, val ahead: Ahead? = null, val soonest: Long? = null)

/** How the meat is expected to warm from here to the target, and when it could get there. */
data class Ahead(val path: List<Pair<Long, Double>>, val low: Long, val high: Long, val time: String)

data class CookState(
    val now: Long,
    val radio: Radio = Radio.On,
    val points: List<Reading> = emptyList(),
    val latest: Reading? = null,
    val goal: Double? = null,
    val alarm: Alarm.Status = Alarm.Status(),
    val perHour: Int? = null,
    val ready: Ready? = null,
    val note: Note? = null,         // worth knowing right now
    val peak: Reading? = null,      // while it rests: the highest it got
)

/**
 * Real time that never jumps while the app runs, even if the phone's clock is corrected.
 */
object AppClock {
    private val offset = System.currentTimeMillis() - SystemClock.elapsedRealtime()
    fun now() = SystemClock.elapsedRealtime() + offset
}

/**
 * The current cook: readings, target, alarm and forecast. One per process, used on the main thread only.
 * MonitorService feeds it and calls [tick] every second.
 */
class Cook(
    private val files: CookFiles,
    private val store: AlarmStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) {
    private var points = files.loadCurrent(clock())
    private var latest = points.lastOrNull()
    private var probe: String? = null            // the thermometer that is from
    private var piece = ArrayList<Reading>()     // the points in the meat that is cooking now
    private var old: List<Reading>? = null      // ... and in the meat the probe came out of, as it may go back into it
    private var odd = false         // the newest reading jumped
    private var radio = Radio.On
    private var heardAt = 0L        // the base's last packet, with or without a reading
    private var noProbe = false     // that one had none
    private var linkBy = 0L         // until then the base may still be getting hold of the probe
    private var ready: Ready? = null
    private var forecastJob: Job? = null
    private var forecastAt = 0L
    private val alarm: Alarm

    private val _state: MutableStateFlow<CookState>
    val state: StateFlow<CookState>

    init {
        val saved = store.load()
        // Without a recent cook there is no signal to lose. Otherwise give the scanner time to hear it again.
        alarm = Alarm(if (points.isNotEmpty()) saved else if (saved.reached) Alarm.Saved() else saved.copy(watching = false, limits = saved.limits?.afresh(clock()), probe = null), clock() + RESTART_GRACE)
        points.indices.forEach { noticeNewPiece(points.subList(0, it), points[it]) }
        _state = MutableStateFlow(CookState(clock()))
        state = _state.asStateFlow()
        publish()
    }

    /** A packet from the base. */
    fun onBroadcast(data: ByteArray) {
        val now = clock()
        val from = Broadcast.probe(data)
        if (!alarm.isFor(from)) return
        Broadcast.decode(data, now)?.let { probe = from; alarm.follow(from); return onReading(it) }
        if (!Broadcast.noProbe(data)) return
        if (now - heardAt > HEARD || (linkBy == 0L && Broadcast.waking(data))) linkBy = now + LINKING
        heardAt = now; noProbe = true
    }

    fun onReading(r: Reading) {
        val first = latest == null
        latest = r
        odd = jumped(points, r, 30_000)
        heardAt = clock(); noProbe = false; linkBy = 0
        if (points.isNotEmpty() && CookFiles.isNewCook(points, r)) forgetCook()
        if (points.isEmpty() || r.time - points.last().time >= SAVE_EVERY) {
            if (noticeNewPiece(points, r)) { ready = null; forecastAt = 0; alarm.newPiece(clock()) }
            points = points + r
            files.append(points.first().time, r)
        }
        if (first) tick()
    }

    /**
     * A sharp drop means the probe came out. The forecast must not learn from the old meat, unless the probe goes back
     * into it, as it does after wrapping: then only the time outside is left out.
     */
    private fun noticeNewPiece(points: List<Reading>, r: Reading): Boolean {
        if (old != null && r.time - old!!.last().time > 45 * 60_000) old = null
        val from = old
        if (from != null && jumped(points, r)) {     // it went back in
            if (abs(r.meat - from.last().meat) < 5) { piece = ArrayList(from + r); old = null } else piece = arrayListOf(r)
            return true
        }
        val warmer = points.asReversed().asSequence().takeWhile { r.time - it.time <= 300_000 }.firstOrNull { it.meat >= r.meat + 10 }
        if (warmer == null) { piece += r; return false }
        if (old == null) old = piece.filter { it.time <= warmer.time }.ifEmpty { listOf(warmer) }
        piece = arrayListOf(r)
        return true
    }

    /** [value] is what the phone knows. If the base is heard without readings, what the base says explains it better. */
    fun onRadio(value: Radio, taken: () -> Boolean = { false }) {
        val now = clock()
        val quiet = latest.let { it == null || now - it.time > 10_000 }
        val why = when {
            value != Radio.On || !quiet -> value
            noProbe && now - heardAt <= HEARD -> if (now < linkBy) Radio.Linking else Radio.NoProbe
            taken() -> Radio.Taken
            else -> value
        }
        if (radio != why) { radio = why; publish() }
    }

    fun setGoal(value: Double?) {
        val before = alarm.saved.goal
        alarm.setGoal(value, clock())
        if (alarm.saved.goal == before) return
        if (alarm.saved.goal == null) { ready = null; forecastJob?.cancel() }
        if (!state.value.alarm.stale) alarm.follow(probe)
        publish()
        refreshForecast(wait = 200)
    }

    /** End cook: a clean graph, and what comes next is another cook. This one is among the past cooks. */
    fun end() {
        if (points.isNotEmpty()) files.end(points.first().time)
        if (state.value.alarm.stale) latest = null
        alarm.setGoal(null, clock()); forgetCook(); publish()
    }

    fun carryOn() { alarm.carryOn(); piece = ArrayList(); ready = null; publish() }     // nothing before says how this spot warms

    /** [why] is the reason that was on the button. Another one that started since goes on ringing. */
    fun stopAlarm(why: Why? = state.value.alarm.why) { alarm.stop(clock(), why); publish() }

    fun setLimits(value: Limits?) { alarm.setLimits(value); publish() }

    /** Every cook, newest first. */
    suspend fun past(): List<List<Reading>> {
        val now = points.firstOrNull()?.time?.takeIf { !state.value.alarm.stale }      // that one isn't over
        return withContext(Dispatchers.IO) { files.past() }.filter { it.first().time != now }
    }

    /** True if the user should hear about [note] now, which is once per cook. */
    fun tell(note: Note) = alarm.tell(note)

    fun tick() {
        publish()
        val last = latest
        if (last != null && clock() - last.time > CookFiles.LONGEST_GAP && !state.value.alarm.ringing) {
            latest = null; forgetCook(); alarm.forgetSignal()
            publish()
        }
        if (clock() - forecastAt >= FORECAST_EVERY) refreshForecast()
    }

    private fun forgetCook() {
        alarm.newPiece(clock())
        points = emptyList(); piece = ArrayList(); old = null; ready = null
        forecastJob?.cancel(); forecastAt = 0
    }

    private fun publish() {
        val now = clock()
        val patience = ready?.soonest?.let { ((it - now) / 10).coerceIn(Alarm.STALE, 10 * 60_000L) } ?: Alarm.STALE
        val status = alarm.check(latest, now, alarm.saved.limits?.check(points), odd, patience, if (alarm.saved.finished) moved(points, alarm.saved.goal!!) else false)
        store.save(alarm.saved)
        val goal = alarm.saved.goal
        val note = when {
            goal == null || status.stale -> null
            status.finished -> Note.Rested.takeIf { !status.under && rested(piece, goal) }
            stalled(piece, goal) -> Note.Stalled
            else -> Note.Stuck.takeIf { status.limits?.heat == Limits.Heat.Stuck }
        }
        _state.value = CookState(
            now = now, radio = radio, points = points, latest = latest, goal = goal, alarm = status,
            perHour = perHour(piece),
            note = note, peak = if (status.finished) piece.asReversed().maxByOrNull { it.meat } else null,
            ready = ready.takeIf { goal != null && !status.stale && !status.done },
        )
    }

    private fun refreshForecast(wait: Long = 0) {
        forecastJob?.cancel()
        val goal = alarm.saved.goal ?: return
        val points = piece.toList()
        if (points.isEmpty()) return
        val held = ready?.ahead != null
        forecastAt = clock()
        forecastJob = scope.launch {
            delay(wait)
            ready = withContext(Dispatchers.Default) { forecastText(points, goal, clock(), held) }
            publish()
        }
    }

    companion object {
        const val SAVE_EVERY = 5_000L
        const val FORECAST_EVERY = 30_000L
        const val RESTART_GRACE = 30_000L
        const val HEARD = 20_000L       // without a packet for this long, the base itself is gone
        const val LINKING = 30_000L     // it was seen to take up to 20 s
        private var instance: Cook? = null

        fun get(context: Context): Cook = instance ?: run {
            // Readable after a restart even before the phone is unlocked.
            val storage = context.applicationContext.createDeviceProtectedStorageContext()
            Settings.load(storage.getSharedPreferences("settings", Context.MODE_PRIVATE))
            Cook(CookFiles(File(storage.filesDir, "cooks")), PrefsStore(storage.getSharedPreferences("cook", Context.MODE_PRIVATE)), MainScope(), AppClock::now)
        }.also { instance = it }
    }
}

/** Keeps the alarm's state across restarts. */
interface AlarmStore {
    fun load(): Alarm.Saved
    fun save(value: Alarm.Saved)
}

private class PrefsStore(private val prefs: SharedPreferences) : AlarmStore {
    private var last: Alarm.Saved? = null

    override fun load() = Alarm.Saved(
        goal = prefs.getString("target", null)?.toDoubleOrNull(),
        reached = prefs.getBoolean("reached", false),
        stoppedAt = prefs.getLong("stoppedAt", 0),
        watching = prefs.getBoolean("watching", false),
        lostStopped = prefs.getLong("lostStopped", 0),
        cooked = prefs.getBoolean("cooked", false),
        over = if (prefs.contains("over")) prefs.getBoolean("over", false) else null,
        limits = prefs.getString("limits", null)?.let { runCatching { limits(it) }.getOrNull() },    // another version may have saved them otherwise
        told = Note.entries.filterTo(HashSet()) { it.name in prefs.getStringSet("told", emptySet())!! },
        probe = prefs.getString("probe", null),
    )

    override fun save(value: Alarm.Saved) {
        if (value == last) return
        last = value
        prefs.edit().clear().putString("target", value.goal?.toString())
            .putBoolean("reached", value.reached).putLong("stoppedAt", value.stoppedAt)
            .putBoolean("watching", value.watching).putLong("lostStopped", value.lostStopped)
            .putBoolean("cooked", value.cooked).apply { value.over?.let { putBoolean("over", it) } }
            .putString("limits", value.limits?.run { "$low $high $since $top $heat" })
            .putStringSet("told", value.told.mapTo(HashSet()) { it.name }).putString("probe", value.probe).apply()
    }

    private fun limits(text: String) = text.split(" ").let { (low, high, since, top, heat) ->
        Limits(low.toDouble(), high.toDouble(), since.toLong(), top.toDouble(), Limits.Heat.valueOf(heat))
    }
}

/** Measured change over the last 10 minutes, as °C per hour. Needs 5 minutes to measure. */
fun perHour(points: List<Reading>): Int? {
    val end = points.lastOrNull() ?: return null
    var i = points.lastIndex
    while (i > 0 && points[i - 1].time >= end.time - 600_000) i--
    val ms = end.time - points[i].time
    return if (ms < 300_000) null else Math.round((end.meat - points[i].meat) / ms * 3_600_000).toInt()
}
