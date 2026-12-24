package dev.samurai.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTest {
    private val t0 = 1_000_000_000L
    private fun at(s: Int) = t0 + s * 1000L
    private fun meat(c: Double, s: Int) = Reading(at(s), c, 100.0)
    private fun alarm(goal: Double = 60.0) = Alarm().apply { setGoal(goal, at(-10)) }
    private fun Alarm.live(c: Double, s: Int) = check(meat(c, s), at(s))
    private fun Alarm.silent(c: Double, last: Int, s: Int) = check(meat(c, last), at(s))

    @Test fun ringsAtTargetUntilStopped() {
        val a = alarm()
        assertFalse(a.live(59.9, 0).ringing)
        assertTrue(a.live(60.0, 5).ringing)
        a.stop()
        val s = a.live(60.4, 10)
        assertFalse(s.ringing); assertTrue(s.finished); assertTrue(s.done)
    }

    @Test fun keepsRingingWhenTheMeatDipsJustBelow() {
        val a = alarm()
        a.live(60.0, 0)
        assertTrue(a.live(59.9, 8).ringing)
        a.stop()
        assertFalse(a.live(59.9, 9).ringing)
        assertFalse(a.live(60.0, 20).ringing)
    }

    @Test fun keepsRingingWhenTheSignalGoesAfterTheTarget() {
        val a = alarm(); a.live(60.0, 0)
        assertTrue(a.silent(60.0, 0, 500).ringing)
        a.stop()
        assertFalse(a.silent(60.0, 0, 501).ringing)
    }

    @Test fun changingTheTargetRearms() {
        val a = alarm(); a.live(44.0, -5); a.live(60.0, 0); a.stop()
        a.setGoal(61.0, at(1))
        assertFalse(a.live(60.5, 5).ringing)
        assertTrue(a.live(61.0, 9).ringing)
    }

    @Test fun enteringTheSameTargetAgainChangesNothing() {
        val a = alarm(); a.live(44.0, -5); a.live(60.0, 0); a.stop()
        a.setGoal(60.0, at(1))
        assertFalse(a.live(60.5, 10).ringing)
    }

    @Test fun quietWhileTheTargetIsBeingChanged() {
        val a = alarm(); a.setGoal(7.0, at(0))
        assertFalse(a.live(44.0, 1).ringing)
        a.setGoal(75.0, at(2))
        assertFalse(a.live(44.0, 10).ringing)
    }

    /** Done at 75, and on the way down to the next piece's 55 the target passes 74, just above the resting meat. */
    @Test fun whatTheTargetPassesWhileSlidingDoesNotCount() {
        val a = alarm(75.0); a.live(70.0, 0); a.live(75.0, 5); a.stop(); a.live(73.5, 60)
        for (g in 74 downTo 55) { a.setGoal(g.toDouble(), at(61)); a.live(73.5, 61) }
        assertTrue(a.live(73.4, 70).ringing)
        a.stop(); a.live(30.0, 80)
        assertEquals(55.0, a.saved.goal!!, 0.0)
        assertTrue(a.live(55.0, 4000).ringing)
    }

    @Test fun targetBelowTheMeatRings() {
        val a = alarm(40.0)
        assertTrue(a.live(44.0, 0).ringing)
    }

    @Test fun ringsWhenTheSignalIsLostAndRearms() {
        val a = alarm(); a.live(44.0, 0)
        assertFalse(a.silent(44.0, 0, 60).ringing)
        assertTrue(a.silent(44.0, 0, 61).ringing)
        a.stop()
        assertFalse(a.silent(44.0, 0, 70).ringing)
        assertFalse(a.live(45.0, 80).ringing)
        assertTrue(a.silent(45.0, 80, 141).ringing)
    }

    @Test fun targetStillRingsAfterALostSignalWasSilenced() {
        val a = alarm(); a.live(44.0, 0); a.silent(44.0, 0, 61); a.stop()
        val quiet = a.silent(44.0, 0, 9000)
        assertFalse(quiet.finished)     // the cook is still on, so listening must go on
        assertTrue(a.live(60.0, 9001).ringing)
    }

    @Test fun quietWhenThereWasNoSignalToLose() {
        assertFalse(alarm().check(null, at(500)).ringing)
        assertFalse(alarm().silent(44.0, 0, 500).ringing)
    }

    @Test fun settingATargetLongAfterTheLastSignalIsQuiet() {
        val a = Alarm(); a.live(44.0, 0)                // yesterday, without a target
        a.setGoal(55.0, at(70_000))
        assertFalse(a.silent(44.0, 0, 70_010).ringing)
        val b = alarm(); b.live(60.0, 0); b.stop()      // finished and put away
        b.setGoal(52.0, at(900))
        assertFalse(b.silent(20.0, 60, 910).ringing)
    }

    @Test fun changingTheTargetWhileTheSignalIsGoneStillWarns() {
        val a = alarm(); a.live(44.0, 0)
        a.setGoal(65.0, at(30))
        assertTrue(a.silent(44.0, 0, 61).ringing)
    }

    @Test fun noTargetNoAlarm() {
        val a = Alarm(); a.live(44.0, 0)
        assertFalse(a.live(99.0, 1).ringing)
        assertFalse(a.silent(99.0, 1, 500).ringing)
        val b = alarm(); b.live(44.0, 0); b.setGoal(null, at(1))
        assertFalse(b.silent(44.0, 0, 500).ringing)
    }

    @Test fun puttingTheProbeAwayAfterACookIsQuiet() {
        val a = alarm(); a.live(44.0, -5); a.live(60.0, 0); a.stop()
        // Cooling, a cold rinse, drying, a warm wash above the target, and into the holder.
        for ((i, c) in listOf(59.0, 50.0, 35.0, 12.0, 21.0, 62.0, 30.0).withIndex()) assertFalse(a.live(c, 10 + i * 60).ringing)
        assertFalse(a.silent(30.0, 370, 900).ringing)
    }

    @Test fun theTargetClearsOnceAFinishedCookIsOver() {
        val a = alarm(); a.live(44.0, -5); a.live(60.0, 0)
        a.live(30.0, 10); assertEquals(60.0, a.saved.goal!!, 0.0)       // not stopped yet, so still ringing
        a.stop(); a.live(30.0, 11); assertNull(a.saved.goal)
        val b = alarm(); b.live(44.0, -5); b.live(60.0, 0); b.stop(); b.live(59.0, 5)
        assertEquals(60.0, b.saved.goal!!, 0.0)
        b.silent(59.0, 5, 70); assertNull(b.saved.goal)
    }

    @Test fun aTargetSetForTheNextPieceStays() {
        val a = alarm(); a.live(44.0, 0); a.live(60.0, 1); a.stop()
        a.setGoal(52.0, at(10))                                     // while the probe still reads 60
        assertTrue(a.live(60.0, 14).ringing); a.stop()
        a.live(8.0, 60); assertEquals(52.0, a.saved.goal!!, 0.0)
        a.live(8.0, 61); assertTrue(a.silent(8.0, 61, 200).ringing)
        assertTrue(a.live(52.0, 5000).ringing)
        val b = alarm(); b.live(44.0, 0); b.live(60.0, 1); b.stop()
        b.setGoal(60.0, at(10)); assertFalse(b.live(60.0, 20).ringing)
        b.live(8.0, 60); assertTrue(b.live(60.0, 5000).ringing)
    }

    @Test fun movingTheProbeToTheNextPieceBeforeStopKeepsItsTarget() {
        val a = alarm(); a.live(44.0, 0); a.live(60.0, 1); a.stop()
        a.setGoal(52.0, at(10)); assertTrue(a.live(60.0, 14).ringing)
        a.live(8.0, 20); a.stop(); a.live(8.0, 21)
        assertEquals(52.0, a.saved.goal!!, 0.0); assertTrue(a.live(52.0, 5000).ringing)
    }

    @Test fun theNextPiecesTargetWaitsQuietlyWhileTheProbeIsHot() {
        val a = alarm(); a.live(44.0, 0); a.live(60.0, 1); a.stop(); a.setGoal(60.0, at(10))
        val s = a.live(61.0, 100)
        assertFalse(s.ringing); assertTrue(s.stopped); assertFalse(s.finished)     // so listening goes on
        assertFalse(a.silent(61.0, 100, 300).ringing); assertFalse(a.live(61.0, 301).ringing)
        a.live(8.0, 400); assertTrue(a.live(60.0, 5000).ringing)
    }

    @Test fun loweringTheTargetHalfwayStillEndsTheCook() {
        val a = alarm(); a.live(44.0, 0); a.live(57.0, 100)
        a.setGoal(55.0, at(110)); assertTrue(a.live(57.0, 120).ringing)
        a.stop(); a.live(30.0, 200); assertNull(a.saved.goal)
        assertFalse(a.silent(30.0, 200, 400).ringing)
    }

    @Test fun nextCookIsWatchedFromItsFirstReading() {
        val a = alarm(); a.live(60.0, 0); a.stop(); a.live(56.0, 9)
        a.setGoal(60.0, at(90_000))
        assertFalse(a.live(56.0, 90_010).ringing)
        assertTrue(a.silent(56.0, 90_010, 90_100).ringing)
        assertTrue(a.live(60.0, 90_200).ringing)
    }

    @Test fun restartGivesTheScannerTimeAndKeepsItsMemory() {
        val a = alarm(); a.live(44.0, 0)
        val b = Alarm(a.saved, quietAfterRestart = at(330))
        assertFalse(b.silent(44.0, 0, 301).ringing)
        assertTrue(b.silent(44.0, 0, 331).ringing)
        b.stop()
        assertFalse(Alarm(b.saved, at(430)).silent(44.0, 0, 500).ringing)
        val c = alarm(); c.live(60.0, 0)                // reached, not stopped, then the app was killed
        assertTrue(Alarm(c.saved, at(330)).silent(60.0, 0, 301).ringing)
    }

    @Test fun targetStaysOnTheDial() {
        val a = alarm(140.0); assertEquals(100.0, a.saved.goal!!, 0.0)
    }
}
