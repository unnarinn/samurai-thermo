package dev.samurai.thermo

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Listens to the thermometer's broadcast and rings the alarm, also with the screen off.
 * It never connects to the thermometer.
 */
class MonitorService : Service() {
    private val scope = MainScope()
    private val cook by lazy { Cook.get(this) }
    private val sound by lazy { AlarmSound(this) { cook.stopAlarm(); step() } }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "thermo:monitor")
            .apply { setReferenceCounted(false) }
    }
    private var scanner: BluetoothLeScanner? = null
    private var scanStarted = 0L
    private var failed = false
    private var radio = Radio.On
    private var wokenAt = 0L
    private var neededAt = SystemClock.elapsedRealtime()
    private var shown = ""
    private var shownAlarm = ""
    private var running = false
    private var finished = false    // the last target was reached

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!allowed(this)) { stopSelf(); return START_NOT_STICKY }
        val end = intent?.action == END_COOK
        if (intent?.action == STOP_ALARM) cook.stopAlarm()
        if (end) cook.setGoal(null)
        if (!running) {
            createChannels()
            try {
                startForeground(MONITOR_ID, monitorNotification(cook.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } catch (e: IllegalStateException) {   // Android refused a start from the background
                stopSelf(); return START_NOT_STICKY
            }
            running = true
            notifications.cancel(ENDED_ID)
            notifications.cancel(ALARM_ID)   // left over if the app was killed while ringing
            scope.launch { while (true) { step(); delay(1000) } }
        } else step()
        if (end && !visible) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    private fun step() {
        val now = SystemClock.elapsedRealtime()
        keepScanning(now)
        cook.onRadio(radio, ::taken)
        cook.tick()
        val s = cook.state.value
        sound.set(s.alarm.ringing)
        notify(s)
        if (visible || needed(s)) neededAt = now
        if (s.alarm.reached) finished = true else if (cooking(s)) finished = false
        if (now - neededAt > patience(s)) {
            if (cooking(s)) notifications.notify(ENDED_ID, endedNotification(ALARM, "Stopped listening", "There was no signal for hours. Open Samurai Thermo to listen again."))
            else if (finished) notifications.notify(ENDED_ID, endedNotification(MONITOR, "Cook finished", "No longer listening. Set a target for the next one."))
            stopSelf()
        }
    }

    /** The thermometer goes quiet while another app on this phone, such as Ninja's own, is connected to it. */
    private fun taken() = try {
        getSystemService(BluetoothManager::class.java).getConnectedDevices(BluetoothProfile.GATT).any { it.name?.startsWith("Ninja") == true }
    } catch (_: SecurityException) { false }

    private fun keepScanning(now: Long) {
        if (wokenAt == 0L || now - wokenAt > RESCAN_EVERY) {
            wokenAt = now
            wakeLock.acquire(2 * RESCAN_EVERY)
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            scanner = null
            scanStarted = 0
            failed = false
            radio = Radio.Off
            return
        }
        // Android quietly weakens scans that run for long, so start afresh every few minutes,
        // and sooner if the signal just stopped: the scan itself may have died.
        val silence = cook.state.value.latest?.let { AppClock.now() - it.time }
        val hurry = if (silence == null) visible else silence in 20_000..600_000
        if (scanner != null && now - scanStarted < (if (hurry) 25_000 else RESCAN_EVERY)) return
        if (scanStarted != 0L && now - scanStarted < 10_000) return   // more than 5 starts in 30 s are ignored
        scanStarted = now
        try {
            scanner?.stopScan(callback)
            scanner = adapter.bluetoothLeScanner
            // A filter is required for results while the screen is off.
            val filter = ScanFilter.Builder().setManufacturerData(Broadcast.COMPANY, byteArrayOf(0), byteArrayOf(0)).build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()
            scanner?.startScan(listOf(filter), settings, callback)
            radio = if (scanner == null) Radio.Off else if (failed) Radio.Failed else Radio.On
        } catch (e: SecurityException) {
            scanner = null
            radio = Radio.NoPermission
        } catch (e: IllegalStateException) {   // Bluetooth went off just now
            scanner = null
            radio = Radio.Off
        }
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (failed) { failed = false; radio = Radio.On }
            result.scanRecord?.getManufacturerSpecificData(Broadcast.COMPANY)?.let(cook::onBroadcast)
        }

        override fun onScanFailed(errorCode: Int) {
            if (errorCode == SCAN_FAILED_ALREADY_STARTED) return
            scanner = null
            failed = true
            radio = Radio.Failed
        }
    }

    override fun onDestroy() {
        scope.cancel()
        try { scanner?.stopScan(callback) } catch (_: SecurityException) {} catch (_: IllegalStateException) {}
        sound.set(false)
        notifications.cancel(ALARM_ID)
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }

    // Notifications

    private fun createChannels() {
        notifications.createNotificationChannel(NotificationChannel(MONITOR, "Current cook", NotificationManager.IMPORTANCE_LOW))
        notifications.createNotificationChannel(NotificationChannel(ALARM, "Alarm", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)   // AlarmSound plays it, at alarm volume
        })
    }

    private fun notify(s: CookState) {
        val text = title(s) + detail(s) + canEnd(s)
        if (text != shown) {
            shown = text
            notifications.notify(MONITOR_ID, monitorNotification(s))
        }
        val alarm = when {
            !s.alarm.ringing -> ""
            s.alarm.reached -> "Target reached"
            s.radio == Radio.NoProbe -> "The base lost the probe"
            s.radio == Radio.Linking && shownAlarm.isNotEmpty() -> shownAlarm    // it may be over in a moment
            else -> "Thermometer signal lost"
        }
        // With the app open, its own Stop button is enough. The notification follows if it is closed.
        // One that is already there keeps up with the reason, which can change.
        if (alarm != shownAlarm && (alarm.isEmpty() || shownAlarm.isNotEmpty() || !visible)) {
            shownAlarm = alarm
            if (alarm.isEmpty()) notifications.cancel(ALARM_ID) else notifications.notify(ALARM_ID, alarmNotification(alarm, s))
        }
    }

    private fun title(s: CookState) = when {
        s.alarm.stale && s.radio == Radio.Linking -> "Connecting to the probe"
        s.alarm.stale && s.radio == Radio.NoProbe -> "The base lost the probe" + (s.latest?.let { ", last seen ${ago(s.now - it.time)}" } ?: "")
        s.latest == null -> "Looking for the thermometer"
        s.alarm.stale -> "No signal, last seen ${ago(s.now - s.latest.time)}"
        s.alarm.done -> "Target reached: ${degrees(s.latest.meat)}°"
        else -> "Meat ${degrees(s.latest.meat)}°"
    }

    private fun detail(s: CookState): String {
        val goal = s.goal ?: return "No target set"
        val time = s.ready?.takeIf { it.label.isNotEmpty() && it.value[0].isDigit() }?.let { " · ready around ${it.value}" } ?: ""
        return "Target ${goalText(goal)}°$time"
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    private fun action(action: String): PendingIntent =
        PendingIntent.getService(this, 1, Intent(this, MonitorService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    private fun Notification.Builder.button(text: String, intent: PendingIntent) = addAction(Notification.Action.Builder(null, text, intent).build())

    private fun monitorNotification(s: CookState): Notification = Notification.Builder(this, MONITOR)
        .setSmallIcon(R.drawable.ic_dial)
        .setContentTitle(title(s)).setContentText(detail(s))
        .setContentIntent(open())
        .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .setCategory(Notification.CATEGORY_STATUS)
        .apply { if (canEnd(s)) button("End cook", action(END_COOK)) }
        .build()

    private fun alarmNotification(title: String, s: CookState): Notification {
        val stop = action(STOP_ALARM)
        return Notification.Builder(this, ALARM)
            .setSmallIcon(R.drawable.ic_dial)
            .setContentTitle(title).setContentText("Meat ${degrees(s.latest?.meat ?: 0.0)}° · ${detail(s)}")
            .setContentIntent(open()).setFullScreenIntent(open(), true)
            .setOngoing(true).setOnlyAlertOnce(true).setDeleteIntent(stop)   // swiping it away stops the alarm
            .setCategory(Notification.CATEGORY_ALARM)
            .button("Stop alarm", stop)
            .apply { if (canEnd(s)) button("End cook", action(END_COOK)) }
            .build()
    }

    private fun endedNotification(channel: String, title: String, text: String) = Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_dial)
        .setContentTitle(title).setContentText(text)
        .setContentIntent(open()).setAutoCancel(true)
        .build()

    companion object {
        private const val STOP_ALARM = "dev.samurai.thermo.STOP_ALARM"
        private const val END_COOK = "dev.samurai.thermo.END_COOK"
        private const val MONITOR = "monitor"
        private const val ALARM = "alarm"
        private const val MONITOR_ID = 1
        private const val ALARM_ID = 2
        private const val ENDED_ID = 3
        private const val RESCAN_EVERY = 5 * 60_000L

        /** Activities on screen. An old one can stop after a new one has started. */
        var started = 0
        val visible get() = started > 0

        val PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

        fun allowed(context: Context) = PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

        fun start(context: Context) = context.startForegroundService(Intent(context, MonitorService::class.java))
    }
}

/** There is a target that hasn't been reached and stopped yet. */
private fun cooking(s: CookState) = s.goal != null && !s.alarm.finished

/** At the target, stopping the alarm already ends the cook. */
private fun canEnd(s: CookState) = cooking(s) && !s.alarm.reached

/** With the app closed, listening goes on for a live cook with a target. */
internal fun needed(s: CookState) = s.alarm.ringing || (cooking(s) && !s.alarm.stale)

/** How long to go on when not [needed]: without a signal, as long as the cook could still be going. */
internal fun patience(s: CookState) = if (cooking(s)) CookFiles.LONGEST_GAP else 60_000L

/** Carries on with a cook that was going when the phone restarted or the app was updated. */
class Resume : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val s = Cook.get(context).state.value
        if (s.goal != null && !s.alarm.finished && s.latest != null && MonitorService.allowed(context)) MonitorService.start(context)
    }
}
