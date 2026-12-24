package dev.samurai.thermo

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.io.File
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
data class Ready(val label: String, val value: String, val detail: String, val ahead: Ahead? = null)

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
    private var pieceStart = 0L     // when the current piece of meat went in, if it replaced a warmer one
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
        alarm = Alarm(if (points.isNotEmpty()) saved else if (saved.reached) Alarm.Saved() else saved.copy(watching = false), clock() + RESTART_GRACE)
        points.indices.forEach { noticeNewPiece(points, it) }
        _state = MutableStateFlow(CookState(clock()))
        state = _state.asStateFlow()
        publish()
    }

    /** A packet from the base. */
    fun onBroadcast(data: ByteArray) {
        val now = clock()
        Broadcast.decode(data, now)?.let { return onReading(it) }
        if (!Broadcast.noProbe(data)) return
        if (now - heardAt > HEARD || (linkBy == 0L && Broadcast.waking(data))) linkBy = now + LINKING
        heardAt = now; noProbe = true
    }

    fun onReading(r: Reading) {
        val first = latest == null
        latest = r
        heardAt = clock(); noProbe = false; linkBy = 0
        if (points.isNotEmpty() && CookFiles.isNewCook(points, r)) forgetCook()
        if (points.isEmpty() || r.time - points.last().time >= SAVE_EVERY) {
            points = points + r
            files.append(points.first().time, r)
            if (noticeNewPiece(points, points.lastIndex)) { ready = null; forecastAt = 0 }
        }
        if (first) tick()
    }

    /** A sharp drop means the probe moved to other meat. The forecast must not learn from the old one. */
    private fun noticeNewPiece(points: List<Reading>, i: Int): Boolean {
        val r = points[i]
        var k = i - 1
        while (k >= 0 && r.time - points[k].time <= 300_000) {
            if (points[k].meat >= r.meat + 10) { pieceStart = r.time; return true }
            k--
        }
        return false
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
        publish()
        refreshForecast(wait = 200)
    }

    fun stopAlarm() { alarm.stop(); publish() }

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
        points = emptyList(); pieceStart = 0; ready = null
        forecastJob?.cancel(); forecastAt = 0
    }

    private fun publish() {
        val now = clock()
        val status = alarm.check(latest, now)
        store.save(alarm.saved)
        val piece = piece()
        _state.value = CookState(
            now = now, radio = radio, points = points, latest = latest, goal = alarm.saved.goal, alarm = status,
            perHour = perHour(piece),
            ready = ready.takeIf { alarm.saved.goal != null && !status.stale && !status.done && !status.finished },
        )
    }

    private fun piece(): List<Reading> =
        if (pieceStart == 0L) points else points.subList(points.indexOfLast { it.time < pieceStart } + 1, points.size)

    private fun refreshForecast(wait: Long = 0) {
        forecastJob?.cancel()
        val goal = alarm.saved.goal ?: return
        val points = piece()
        if (points.isEmpty()) return
        forecastAt = clock()
        forecastJob = scope.launch {
            delay(wait)
            ready = withContext(Dispatchers.Default) { forecastText(points, goal, clock()) }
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
        silenced = prefs.getBoolean("silenced", false),
        watching = prefs.getBoolean("watching", false),
        lostSilenced = prefs.getBoolean("lostSilenced", false),
        cooked = prefs.getBoolean("cooked", false),
    )

    override fun save(value: Alarm.Saved) {
        if (value == last) return
        last = value
        prefs.edit().putString("target", value.goal?.toString())
            .putBoolean("reached", value.reached).putBoolean("silenced", value.silenced)
            .putBoolean("watching", value.watching).putBoolean("lostSilenced", value.lostSilenced)
            .putBoolean("cooked", value.cooked).apply()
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
