package dev.samurai.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun temps(s: String) = Broadcast.decode(hex(s), 0)?.let { it.meat to it.ambient }

    /** Packets captured from a real WP100, with a made-up address for its probe. */
    @Test fun realPackets() {
        assertEquals(6.0 to 38.0, temps("06640101665544332211ac01ec03"))
        assertEquals(6.1 to 38.1, temps("06640101665544332211ad01ed03"))
        assertEquals(6.4 to 39.3, temps("06640101665544332211b3010304"))
        assertEquals(6.8 to 41.0, temps("06640101665544332211ba012204"))
    }

    @Test fun belowZeroFahrenheit() = assertEquals(-18.3 to -17.8, temps("06640101665544332211f6ff0000"))

    /** Captured when the base lost the probe, while it was finding it again, and when it woke up. */
    @Test fun noValueIsNotATemperature() {
        for (s in listOf("06640001665544332211ffffffff", "06640101665544332211ffffffff", "06640101665544332211ac01ffff", "06640001000000000000ffffffff")) {
            assertNull(temps(s)); assertTrue(Broadcast.noProbe(hex(s)))
        }
        assertFalse(Broadcast.noProbe(hex("06640101665544332211ac01ec03")))
        assertFalse(Broadcast.noProbe(hex("ffff")))
    }

    @Test fun wakingUp() {
        assertTrue(Broadcast.waking(hex("06640001000000000000ffffffff")))
        assertFalse(Broadcast.waking(hex("06640001665544332211ffffffff")))
    }

    /** The probe broadcasts for a moment too, when it leaves its case. That says nothing about the base. */
    @Test fun theProbesOwnPacketIsIgnored() {
        val s = "0f0000000000000000665544332211ffffffff"
        assertNull(temps(s)); assertFalse(Broadcast.noProbe(hex(s)))
    }

    @Test fun rejectsJunk() {
        assertNull(temps("06640101665544332211ac01"))
        assertNull(temps("06640101665544332211ac01ec0300"))
        assertNull(temps("06640101665544332211ff7fec03"))
        assertNull(temps(""))
    }
}
