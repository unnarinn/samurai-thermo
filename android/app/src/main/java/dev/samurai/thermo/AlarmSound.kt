package dev.samurai.thermo

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.view.KeyEvent

/**
 * The phone's own alarm sound, at alarm volume, repeating until stopped.
 * [onButton] is called when a volume or headset button is pressed while it rings, in any app and with the screen off,
 * with the reason it was ringing for.
 */
class AlarmSound(private val context: Context, private val onButton: (Why) -> Unit) {
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val audio = context.getSystemService(AudioManager::class.java)
    private val likeAnAlarm = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(likeAnAlarm).build()
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var buttons: MediaSession? = null
    private var why: Why? = null
    private var since = 0L
    private val on get() = why != null

    fun set(reason: Why?) {
        if (reason == why) return
        val ringing = reason != null
        val same = ringing == on
        why = reason; since = SystemClock.elapsedRealtime()
        if (same) return
        // Pauses music and videos. They would drown out the alarm, and get the volume buttons instead of it.
        if (ringing) audio.requestAudioFocus(focus) else audio.abandonAudioFocusRequest(focus)
        if (ringing) start() else stop()
        buttons?.release()
        buttons = if (ringing) buttons() else null
    }

    private fun start() {
        vibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
        val sounds = listOfNotNull(
            runCatching { RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM) }.getOrNull(),
            Settings.System.DEFAULT_ALARM_ALERT_URI, Settings.System.DEFAULT_RINGTONE_URI,
        )
        for (uri in sounds) {
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(likeAnAlarm)
                p.setDataSource(context, uri)
                p.isLooping = true
                p.setOnErrorListener { _, _, _ -> if (on) { stop(); start() }; true }   // sound system restarted
                p.prepare()
                p.start()
                player = p
                return
            } catch (_: Exception) { p.release() }   // missing or unreadable sound: try the next one
        }
        // No usable alarm sound on this phone, so beep instead.
        tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100).apply { startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK) } }.getOrNull()
    }

    /** Android sends these buttons to whatever is playing, so while ringing the alarm says it is, with a volume of its own. */
    private fun buttons() = MediaSession(context, "alarm").apply {
        // A press in the first moment was meant for something else, and would stop an alarm nobody noticed.
        fun pressed() { if (SystemClock.elapsedRealtime() - since > 700) why?.let(onButton) }
        setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(intent: Intent): Boolean {
                if (intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)?.action == KeyEvent.ACTION_DOWN) pressed()
                return true
            }
        })
        setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 1, 1) {
            override fun onAdjustVolume(direction: Int) { if (direction != 0) pressed() }
        })
        setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
        isActive = true
    }

    private fun stop() {
        vibrator.cancel()
        player?.release(); player = null
        tone?.release(); tone = null
    }
}

/** Why the alarm would not be heard, or null if it will be. */
fun silenced(context: Context): String? {
    val n = context.getSystemService(NotificationManager::class.java)
    val audio = context.getSystemService(AudioManager::class.java)
    val volume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
    val muted = when (n.currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_NONE -> true
        NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
            n.consolidatedNotificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0
        else -> false
    }
    return when {
        muted -> "Do Not Disturb silences the alarm"
        volume == 0 -> "Alarm volume is at zero"
        // Many phones don't go all the way to zero.
        volume * 6 < audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) -> "Alarm volume is very low"
        else -> null
    }
}
