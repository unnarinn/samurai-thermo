package dev.samurai.thermo

import kotlin.math.floor

/** One reading. Time is in epoch milliseconds, temperatures in °C. */
data class Reading(val time: Long, val meat: Double, val ambient: Double)

/**
 * The thermometer's Bluetooth broadcast: manufacturer data for company 0x0C4F, 14 bytes.
 *
 *     0-3    06 64 01 01   byte 2 is 0 when the base has no link to the probe; the rest never changes
 *                          (byte 1 looks like a battery level, but is 100 on a nearly empty one too)
 *     4-9    probe Bluetooth address, reversed. Zeros for a few seconds after the base wakes up
 *     10-11  meat temperature, tenths of a degree F, little-endian
 *     12-13  ambient temperature, same format
 *                          FF FF means there is no value
 */
object Broadcast {
    const val COMPANY = 0x0C4F

    fun decode(data: ByteArray, time: Long): Reading? {
        if (data.size != 14) return null
        val meat = celsius(data, 10) ?: return null
        val ambient = celsius(data, 12) ?: return null
        return Reading(time, meat, ambient)
    }

    /** The base is there, but has no values from the probe. */
    fun noProbe(data: ByteArray) = data.size == 14 && (raw(data, 10) == NONE || raw(data, 12) == NONE)

    /** The base just woke up, and doesn't know its probe yet. */
    fun waking(data: ByteArray) = noProbe(data) && probe(data) == null

    /** Tells one thermometer from another. Null when the packet has no address. */
    fun probe(data: ByteArray): String? = if (data.size != 14 || (4..9).all { data[it] == 0.toByte() }) null else data.copyOfRange(4, 10).toHexString()

    private const val NONE = -1
    private fun raw(data: ByteArray, at: Int) = (data[at].toInt() and 0xFF) or (data[at + 1].toInt() shl 8)

    private fun celsius(data: ByteArray, at: Int): Double? {
        val raw = raw(data, at)
        val f = raw / 10.0
        if (raw == NONE || f < -40 || f > 1000) return null
        return floor((f - 32) / 1.8 * 10 + 0.5) / 10
    }
}
