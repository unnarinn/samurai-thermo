package dev.samurai.thermo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Debug builds only, for the emulator, which has no thermometer:
 * adb shell am broadcast -n dev.samurai.thermo/.FakeReading --es meat 44.0 --es ambient 118.4
 * Or a whole packet, here from a base that lost the probe. Repeat it, as the base does:
 * adb shell am broadcast -n dev.samurai.thermo/.FakeReading --es packet 06640001665544332211ffffffff
 */
class FakeReading : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("packet")?.let { hex ->
            Cook.get(context).onBroadcast(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        }
        val meat = intent.getStringExtra("meat")?.toDoubleOrNull() ?: return
        val ambient = intent.getStringExtra("ambient")?.toDoubleOrNull() ?: return
        Cook.get(context).onReading(Reading(AppClock.now(), meat, ambient))
    }
}
