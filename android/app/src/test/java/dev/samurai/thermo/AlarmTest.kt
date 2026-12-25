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
    private var now = t0
    private fun Alarm.live(c: Double, s: Int) = check(meat(c, s), at(s).also { now = it })
    private fun Alarm.silent(c: Double, last: Int, s: Int) = check(meat(c, last), at(s).also { now = it })

    @Test fun ringsAtTargetUntilStopped() {
        val a = alarm()
        assertFalse(a.live(59.9, 0).ringing)
        assertTrue(a.live(60.0, 5).ringing)
        a.stop(now)
        val s = a.live(60.4, 10)
        assertFalse(s.ringing); assertTrue(s.finished); assertTrue(s.done)
    }

    @Test fun keepsRingingWhenTheMeatDipsJustBelow() {
        val a = alarm()
        a.live(60.0, 0)
        assertTrue(a.live(59.9, 8).ringing)
        a.stop(now)
        assertFalse(a.live(59.9, 9).ringing)
        assertFalse(a.live(60.0, 20).ringing)
    }

    @Test fun keepsRingingWhenTheSignalGoesAfterTheTarget() {
        val a = alarm(); a.live(60.0, 0)
        assertTrue(a.silent(60.0, 0, 500).ringing)
        a.stop(now)
        assertFalse(a.silent(60.0, 0, 501).ringing)
    }

    @Test fun quietWhileTheTargetIsBeingChanged() {
        val a = alarm(); a.setGoal(7.0, at(0))
        assertFalse(a.live(44.0, 1).ringing)
        a.setGoal(75.0, at(2))
        assertFalse(a.live(44.0, 10).ringing)
    }

    /** Done at 75, and on the way down to the next piece's 55 the target passes 74, just above the resting meat. */
    @Test fun whatTheTargetPassesWhileSlidingDoesNotCount() {
        val a = alarm(75.0); a.live(70.0, 0); a.live(75.0, 5); a.stop(now); a.live(73.5, 60)
        for (g in 74 downTo 55) { a.setGoal(g.toDouble(), at(61)); a.live(73.5, 61) }
        assertTrue(a.live(73.4, 70).ringing)
        a.stop(now); a.live(30.0, 80)
        assertEquals(55.0, a.saved.goal!!, 0.0)
        assertTrue(a.live(55.0, 4000).ringing)
    }

    @Test fun ringsWhenTheSignalIsLostAndRearms() {
        val a = alarm(); a.live(44.0, 0)
        assertFalse(a.silent(44.0, 0, 60).ringing)
        assertTrue(a.silent(44.0, 0, 61).ringing)
        a.stop(now)
        assertFalse(a.silent(44.0, 0, 70).ringing)
        assertFalse(a.live(45.0, 80).ringing)
        assertTrue(a.silent(45.0, 80, 141).ringing)
    }

    @Test fun targetStillRingsAfterALostSignalWasSilenced() {
        val a = alarm(); a.live(44.0, 0); a.silent(44.0, 0, 61); a.stop(now)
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
        val b = alarm(); b.live(60.0, 0); b.stop(now)      // finished and put away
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
        val a = alarm(); a.live(44.0, -5); a.live(60.0, 0); a.stop(now)
        // Cooling, a cold rinse, drying, a warm wash above the target, and into the holder.
        for ((i, c) in listOf(59.0, 50.0, 35.0, 12.0, 21.0, 62.0, 30.0).withIndex()) assertFalse(a.live(c, 10 + i * 60).ringing)
        assertFalse(a.silent(30.0, 370, 900).ringing)
    }

    @Test fun theTargetClearsOnceAFinishedCookIsOver() {
        val a = alarm(); a.live(44.0, -5); a.live(60.0, 0)
        a.live(30.0, 10); assertEquals(60.0, a.saved.goal!!, 0.0)       // not stopped yet, so still ringing
        a.stop(now); a.live(30.0, 11); assertNull(a.saved.goal)
        val b = alarm(); b.live(44.0, -5); b.live(60.0, 0); b.stop(now); b.live(59.0, 5)
        assertEquals(60.0, b.saved.goal!!, 0.0)
        b.silent(59.0, 5, 70); assertEquals(60.0, b.saved.goal!!, 0.0)       // resting under foil can be hard to hear
        b.silent(59.0, 5, 700); assertNull(b.saved.goal)
    }

    @Test fun aTargetSetForTheNextPieceStays() {
        val a = alarm(); a.live(44.0, 0); a.live(60.0, 1); a.stop(now)
        a.setGoal(52.0, at(10))                                     // while the probe still reads 60
        assertTrue(a.live(60.0, 14).ringing); a.stop(now)
        a.live(8.0, 60); assertEquals(52.0, a.saved.goal!!, 0.0)
        a.live(8.0, 61); assertTrue(a.silent(8.0, 61, 200).ringing)
        assertTrue(a.live(52.0, 5000).ringing)
    }

    @Test fun movingTheProbeToTheNextPieceBeforeStopKeepsItsTarget() {
        val a = alarm(); a.live(44.0, 0); a.live(60.0, 1); a.stop(now)
        a.setGoal(52.0, at(10)); assertTrue(a.live(60.0, 14).ringing)
        a.live(8.0, 20); a.stop(now); a.live(8.0, 21)
        assertEquals(52.0, a.saved.goal!!, 0.0); assertTrue(a.live(52.0, 5000).ringing)
    }

    @Test fun theNextPiecesTargetWaitsQuietlyWhileTheProbeIsHot() {
        val a = alarm(); a.live(44.0, 0); a.live(60.0, 1); a.stop(now); a.setGoal(60.0, at(10))
        val s = a.live(61.0, 100)
        assertFalse(s.ringing); assertTrue(s.stopped); assertFalse(s.finished)     // so listening goes on
        assertFalse(a.silent(61.0, 100, 300).ringing); assertFalse(a.live(61.0, 301).ringing)
        a.live(8.0, 400); assertTrue(a.live(60.0, 5000).ringing)
    }

    @Test fun loweringTheTargetHalfwayStillEndsTheCook() {
        val a = alarm(); a.live(44.0, 0); a.live(57.0, 100)
        a.setGoal(55.0, at(110)); assertTrue(a.live(57.0, 120).ringing)
        a.stop(now); a.live(30.0, 200); assertNull(a.saved.goal)
        assertFalse(a.silent(30.0, 200, 400).ringing)
    }

    @Test fun nextCookIsWatchedFromItsFirstReading() {
        val a = alarm(); a.live(60.0, 0); a.stop(now); a.live(56.0, 9)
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
        b.stop(now)
        assertFalse(Alarm(b.saved, at(430)).silent(44.0, 0, 500).ringing)
        val c = alarm(); c.live(60.0, 0)                // reached, not stopped, then the app was killed
        assertTrue(Alarm(c.saved, at(330)).silent(60.0, 0, 301).ringing)
    }

    @Test fun targetStaysOnTheDial() {
        val a = alarm(140.0); assertEquals(100.0, a.saved.goal!!, 0.0)
    }

    @Test fun aStoppedLostSignalRingsAgainAfterAWhile() {
        val a = alarm(); a.live(44.0, 0); assertTrue(a.silent(44.0, 0, 61).ringing); a.stop(now); a.stop(now, Why.Lost)    // a double tap
        assertFalse(a.silent(44.0, 0, 900).ringing)
        a.silent(44.0, 0, 970).run { assertEquals(Why.Lost, why); assertFalse(stopped) }; a.stop(now)
        assertFalse(a.silent(44.0, 0, 9000).ringing)        // stopped twice is meant
        a.live(44.0, 9010); assertEquals(Why.Lost, a.silent(44.0, 9010, 9071).why)
    }

    @Test fun stopOnlyStopsWhatWasShown() {
        val a = alarm(); a.live(44.0, 0); assertEquals(Why.Lost, a.silent(44.0, 0, 61).why)
        assertEquals(Why.Target, a.live(60.0, 62).why)      // back, and done meanwhile
        a.stop(now, Why.Lost); assertEquals(Why.Target, a.live(60.0, 63).why)
    }

    @Test fun aLongerGapIsFineWhenThereAreHoursLeft() {
        val a = alarm(); a.live(44.0, 0)
        val s = a.check(meat(44.0, 0), at(500), wait = 600_000)
        assertTrue(s.stale); assertFalse(s.ringing)
        assertEquals(Why.Lost, a.check(meat(44.0, 0), at(601), wait = 600_000).why)
    }

    @Test fun anOddReadingIsNotTheTarget() {
        val a = alarm(93.0); a.live(73.0, 0)
        assertFalse(a.check(meat(93.4, 5), at(5), odd = true).ringing)
        assertFalse(a.live(73.0, 10).ringing); assertTrue(a.live(93.0, 9000).ringing)
    }

    @Test fun ringsOnceMoreIfTheMeatStaysInTheHeat() {
        val a = alarm(); a.live(44.0, -5); a.live(60.0, 0); a.stop(now)
        assertFalse(a.live(62.0, 300).ringing); assertFalse(a.live(62.9, 700).ringing)
        assertEquals(Why.Over, a.live(63.0, 710).why); a.stop(now)
        assertFalse(a.live(66.0, 2000).ringing)
        val b = alarm(); b.live(44.0, -5); b.live(60.0, 0); b.stop(now)
        assertFalse(b.check(Reading(at(900), 64.0, 30.0), at(900)).ringing)     // resting on the counter
    }

    @Test fun raisingTheTargetBecauseItWasntDoneIsTheSameCook() {
        val limits = Limits(80.0, 120.0, at(0))
        val a = alarm(); a.setLimits(limits); a.live(50.0, 0); a.live(60.0, 10); a.stop(now); a.tell(Note.Stuck)
        a.setGoal(65.0, at(20))
        assertEquals(limits, a.saved.limits); assertTrue(Note.Stuck in a.saved.told)
        assertFalse(a.live(61.0, 30).ringing)
        assertTrue(a.live(65.0, 40).ringing)
        a.stop(now)
        a.setGoal(50.0, at(50))     // for the next piece, in the same oven
        assertEquals(limits, a.saved.limits); assertTrue(a.saved.told.isEmpty())
    }

    @Test fun checkingAnotherSpotAfterStopIsNotTheEnd() {
        val a = alarm(75.0); a.live(60.0, 0); a.live(75.0, 10); a.stop(now)
        fun open(c: Double, s: Int, moved: Boolean?) = a.check(Reading(at(s), c, 50.0), at(s), moved = moved)     // the oven door is open
        assertFalse(open(72.0, 20, null).under); assertTrue(open(68.0, 40, true).under); assertTrue(open(68.5, 900, true).under)
        assertEquals(75.0, a.saved.goal!!, 0.0)
        assertEquals(Why.Over, a.live(78.0, 1000).why)
        assertNull(a.check(Reading(at(1005), 77.0, 40.0), at(1005)).why)      // taken out
        open(8.0, 1100, true); assertNull(a.saved.goal)     // cold meat
    }

    @Test fun limitsRingOnlyOnTheWayToTheTarget() {
        val bad = Limits(90.0, 110.0, 0, 100.0, Limits.Heat.Low)
        val a = alarm(); a.setLimits(bad.copy(heat = Limits.Heat.Fine))
        assertFalse(a.live(44.0, 0).ringing)
        assertEquals(Why.Heat, a.check(meat(45.0, 5), at(5), bad).why); a.stop(now)
        assertFalse(a.live(45.0, 6).ringing); assertEquals(90.0, a.saved.limits!!.low, 0.0)
        assertEquals(Why.Target, a.check(meat(60.0, 9), at(9), bad).why)
        assertNull(a.live(60.0, 10).limits)
        a.setGoal(null, at(20)); assertNull(a.saved.limits)
    }

    @Test fun aLargeCutIsFollowedWhileItRests() {
        val a = alarm(95.0); a.live(44.0, -5); a.live(95.0, 0); a.stop(now)
        assertTrue(a.live(70.0, 9000).finished); assertEquals(95.0, a.saved.goal!!, 0.0)
        a.live(59.0, 12000); assertNull(a.saved.goal)
    }

    @Test fun notesAreToldOnce() {
        val a = alarm(); assertTrue(a.tell(Note.Stalled)); assertFalse(a.tell(Note.Stalled)); assertTrue(a.tell(Note.Rested))
        a.setGoal(70.0, at(0)); assertFalse(a.tell(Note.Stalled)); a.setGoal(null, at(1)); a.setGoal(70.0, at(2)); assertTrue(a.tell(Note.Stalled))
    }

    @Test fun aTargetInFahrenheitRingsWhenTheScreenSaysSo() {
        val a = alarm(inside160()); assertFalse(a.live(71.0, 0).ringing); assertEquals(Why.Target, a.live(71.1, 1).why)
        val b = alarm(60.0); assertFalse(b.live(59.9, 0).ringing); assertTrue(b.live(60.0, 1).ringing)
    }

    private fun inside160() = (160 - 32) / 1.8
}
