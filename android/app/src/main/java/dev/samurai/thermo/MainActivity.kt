package dev.samurai.thermo

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val cook by lazy { Cook.get(this) }

    private val askPermissions = registerForActivityResult(RequestMultiplePermissions()) {
        // If Android no longer shows the question, open the app's settings instead.
        if (openSettingsIfRefused && !granted() && !mayAskAgain()) {
            openSettings(packageName)
        }
        listen()
    }
    private val enableBluetooth = registerForActivityResult(StartActivityForResult()) { listen() }
    private var openSettingsIfRefused = false
    private var stoppedAt = 0L
    private var canNotify by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Look.night = resources.configuration.isNightModeActive
        val bars = if (Look.night) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val audio = getSystemService(AudioManager::class.java)
        val notifications = getSystemService(NotificationManager::class.java)
        val actions = Actions(
            setGoal = { cook.setGoal(it) },
            stopAlarm = { stoppedAt = SystemClock.elapsedRealtime(); cook.stopAlarm(); if (MonitorService.allowed(this)) MonitorService.start(this) },
            endCook = {
                // This button moves to where Stop alarm was, so a double tap there must not end the cook.
                if (SystemClock.elapsedRealtime() - stoppedAt > 1000) { cook.setGoal(null); if (MonitorService.allowed(this)) MonitorService.start(this) }
            },
            allow = { openSettingsIfRefused = !mayAskAgain(); ask() },
            turnOnBluetooth = { enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            openNinja = { openSettings("com.sharkninja.ninja.connected.kitchen") },
            explain = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() },
        )
        setContent {
            val state by cook.state.collectAsState()
            val silent = when {
                silencedByDoNotDisturb(notifications) -> "Do Not Disturb is silencing alarms, so the alarm can't be heard"
                audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0 -> "Your phone's alarm volume is at zero, so the alarm can't be heard"
                else -> null
            }
            CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(Look.goal, Look.goal.copy(alpha = .3f))) {
                Screen(state, silent, canNotify, actions)
            }
        }
        // Not from the screen's own code, which is paused while the phone is locked.
        lifecycleScope.launch { cook.state.map { it.alarm.ringing }.distinctUntilChanged().collect(::overLockScreen) }
        // Keep the shown ages right even when the service can't run.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { cook.tick(); delay(1000) } } }
        if (savedInstanceState == null && !granted()) { openSettingsIfRefused = false; ask() }
    }

    override fun onStart() {
        super.onStart()
        MonitorService.started++
        listen()
    }

    override fun onStop() {
        MonitorService.started--
        super.onStop()
    }

    private fun silencedByDoNotDisturb(n: NotificationManager) = when (n.currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_NONE -> true
        NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
            n.consolidatedNotificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0
        else -> false
    }

    private fun openSettings(app: String) = try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app, null)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Couldn't open that app's settings", Toast.LENGTH_LONG).show()
    }

    private fun wanted() = MonitorService.PERMISSIONS + Manifest.permission.POST_NOTIFICATIONS
    private fun granted() = wanted().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private fun mayAskAgain() = wanted().any(::shouldShowRequestPermissionRationale)
    private fun ask() = askPermissions.launch(wanted())

    private fun listen() {
        canNotify = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        if (MonitorService.allowed(this)) MonitorService.start(this) else cook.onRadio(Radio.NoPermission)
    }

    private fun overLockScreen(on: Boolean) { setShowWhenLocked(on); setTurnScreenOn(on) }
}
