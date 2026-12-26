package dev.samurai.thermo

import java.io.File
import java.time.ZoneOffset
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CookTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 1_800_000_000_000L
    private val store = object : AlarmStore {
        var value = Alarm.Saved()
        override fun load() = value
        override fun save(value: Alarm.Saved) { this.value = value }
    }
    // The app does everything on one thread. Here the forecast is left out instead of running on another.
    private val never = object : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {}
    }
    private fun cook() = Cook(CookFiles(folder.root), store, CoroutineScope(never)) { now }
    private fun Cook.hear(meat: Double, minutes: Int = 0, seconds: Int = 0) {
        now += minutes * 60_000L + seconds * 1000L
        onReading(Reading(now, meat, 100.0)); tick()
    }
    /** Readings are saved on a thread of their own. */
    private fun written() = Thread.sleep(500)
    private fun write(name: String, text: String) = File(folder.root, name).writeText(text)

    @Test fun savesEveryFiveSeconds() {
        val c = cook()
        repeat(21) { c.hear(20.0, seconds = 1) }
        assertEquals(5, c.state.value.points.size)
    }

    @Test fun outOfRangeForAnHourKeepsTheCook() {
        val c = cook(); c.hear(40.0); c.hear(44.0, 65)
        assertEquals(2, c.state.value.points.size)
    }

    @Test fun pastCooksAreWhole() {
        fun file(start: Long, from: Double, minutes: Int) = write("$start.csv", (0..minutes).joinToString("") { "${start + it * 60_000L},${from + it},100.0\n" })
        val hour = 3_600_000L
        file(now - 90 * hour, 10.0, 40); file(now - 89 * hour, 52.0, 10)      // one cook, with the phone out of range for a while
        file(now - 50 * hour, 20.0, 5)                                         // the probe was only out of its holder
        file(now - 30 * hour, 5.0, 50); file(now - hour / 2, 5.0, 25)
        val c = cook()
        assertEquals(listOf(30.0, 55.0, 62.0), kotlinx.coroutines.runBlocking { c.past() }.map { p -> p.maxOf { it.meat } })
    }

    @Test fun colderMeatAfterABreakIsANewCook() {
        val c = cook(); c.hear(60.0); c.hear(6.0, 45)
        assertEquals(listOf(6.0), c.state.value.points.map { it.meat })
    }

    @Test fun newMeatAfterTheProbeCooledInTheKitchenIsANewCook() {
        val c = cook(); c.hear(60.0); c.hear(22.0, 5); c.hear(15.0, 90)
        assertEquals(1, c.state.value.points.size)
    }

    @Test fun aFinishedCookIsForgottenAfterHours() {
        val c = cook(); c.setGoal(60.0); now += 5_000; c.hear(60.0); c.stopAlarm()
        now += 7 * 3_600_000L; c.tick()
        assertNull(c.state.value.latest); assertTrue(c.state.value.points.isEmpty()); assertFalse(c.state.value.alarm.ringing)
    }

    @Test fun aRingingLostSignalIsNotForgotten() {
        val c = cook(); c.setGoal(60.0); now += 40_000; c.hear(44.0)
        now += 7 * 3_600_000L; c.tick(); c.tick()
        assertTrue(c.state.value.alarm.ringing)
    }

    private val reading = "06640101665544332211ac01ec03"
    private val lost = "06640001665544332211ffffffff"
    private val waking = "06640001000000000000ffffffff"
    private val linked = "06640101665544332211ffffffff"     // but no reading yet

    /** The same packet every second, and what the app makes of the last one. */
    private fun Cook.packets(hex: String, seconds: Int): Radio {
        repeat(seconds) {
            now += 1000
            onBroadcast(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()); onRadio(Radio.On); tick()
        }
        return state.value.radio
    }
    private fun Cook.nothing(seconds: Int): Radio { repeat(seconds) { now += 1000; onRadio(Radio.On); tick() }; return state.value.radio }

    @Test fun tellsALostProbeFromALostBase() {
        val c = cook(); c.setGoal(60.0); now += 40_000
        assertEquals(Radio.On, c.packets(reading, 5))
        assertEquals(Radio.On, c.packets(lost, 9))          // a short gap is nothing
        assertEquals(Radio.NoProbe, c.packets(lost, 5))
        c.packets(lost, 60); assertTrue(c.state.value.alarm.ringing)
        assertEquals(Radio.On, c.nothing(21))               // now the base is gone too
        c.packets(reading, 1); assertFalse(c.state.value.alarm.ringing)
    }

    @Test fun aLostProbeStaysLostUntilThereIsAReading() {
        val c = cook(); c.packets(reading, 5); c.packets(lost, 40)
        assertEquals(Radio.NoProbe, c.packets(linked, 1)); assertEquals(Radio.On, c.packets(reading, 1))
    }

    @Test fun takingTheProbeOutOfItsCaseIsNotALostProbe() {
        val c = cook()
        assertEquals(Radio.Linking, c.packets(waking, 8)); assertEquals(Radio.Linking, c.packets(linked, 1))
        assertEquals(Radio.On, c.packets(reading, 5))
        c.nothing(12)       // back in for a moment only
        assertEquals(Radio.Linking, c.packets(waking, 8)); assertEquals(Radio.On, c.packets(reading, 1))
        c.nothing(3600)
        assertEquals(Radio.Linking, c.packets(waking, 8)); assertEquals(Radio.On, c.packets(reading, 1))
    }

    /** Recorded with the probe in the meat: after minutes without a sound the base took 20 s to find it. */
    @Test fun aBaseThatIsBackGetsTimeToFindTheProbe() {
        val c = cook(); c.packets(reading, 5); c.nothing(470)
        assertEquals(Radio.Linking, c.packets(lost, 20)); assertEquals(Radio.On, c.packets(reading, 1))
    }

    private val neighbours = "06640101ffeeddccbbaa7805ec03"      // at 60°

    @Test fun aTargetIsForOneThermometer() {
        val c = cook(); c.packets(reading, 5); c.setGoal(60.0); now += 5_000
        c.packets(neighbours, 5); assertFalse(c.state.value.alarm.ringing); assertEquals(6.0, c.state.value.latest!!.meat, 0.0)
        c.packets(reading, 5); written()
        val again = cook(); again.packets(neighbours, 40)       // also after a restart
        assertFalse(again.state.value.alarm.reached)
        again.packets(neighbours, 60); assertEquals(Why.Lost, again.state.value.alarm.why)       // it doesn't hide a lost signal
        again.end(); again.packets(neighbours, 1); assertEquals(60.0, again.state.value.latest!!.meat, 0.0)
    }

    /** Such as a new one, or the other of two. */
    @Test fun aTargetSetInAdvanceIsForTheThermometerThatComes() {
        val c = cook(); c.packets(reading, 5); now += 7 * 3_600_000L; c.tick()
        c.setGoal(70.0); c.packets(neighbours, 1); assertEquals(60.0, c.state.value.latest!!.meat, 0.0)
    }

    @Test fun connectingDoesNotGoOnForever() {
        for (s in listOf(waking, linked, lost)) {
            val c = cook(); c.nothing(60)
            assertEquals(Radio.Linking, c.packets(s, 29)); assertEquals(Radio.NoProbe, c.packets(s, 3))
        }
    }

    @Test fun whatThePhoneKnowsComesFirst() {
        val c = cook(); c.packets(lost, 40)
        c.onRadio(Radio.Off); assertEquals(Radio.Off, c.state.value.radio)
        c.onRadio(Radio.On) { true }; assertEquals(Radio.NoProbe, c.state.value.radio)
        now += 21_000; c.onRadio(Radio.On) { true }; assertEquals(Radio.Taken, c.state.value.radio)
    }

    @Test fun endingACookStopsTheAlarmAndTheListeningAndClearsTheGraph() {
        val c = cook(); c.setGoal(60.0); now += 40_000; c.hear(44.0); c.hear(45.0, 1)
        now += 61_000; c.tick()
        assertTrue(c.state.value.alarm.ringing); assertTrue(needed(c.state.value))
        c.end(); c.tick()
        val s = c.state.value
        assertFalse(s.alarm.ringing); assertFalse(needed(s)); assertEquals(60_000L, patience(s)); assertTrue(s.points.isEmpty()); assertNull(s.latest)
        now += 3_600_000; c.tick(); assertFalse(c.state.value.alarm.ringing)
        c.hear(46.0); assertEquals(1, c.state.value.points.size)
    }

    @Test fun anEndedCookIsAPastCookAndStaysEnded() {
        val c = cook(); c.setGoal(60.0)
        for (i in 0..30) c.hear(20.0 + i, 1)
        c.end(); assertEquals(50.0, c.state.value.latest!!.meat, .0)      // the thermometer is still on
        written()
        val again = cook(); assertTrue(again.state.value.points.isEmpty()); assertNull(again.state.value.goal)
        for (i in 0..15) again.hear(50.0 + i, 1)
        written()
        assertEquals(16, cook().state.value.points.size)
        fun past() = kotlinx.coroutines.runBlocking { again.past() }.map { p -> p.maxOf { it.meat } }
        assertEquals(listOf(50.0), past())        // the other one is still running
        now += 3_600_000; again.tick(); assertEquals(listOf(65.0, 50.0), past())
    }

    @Test fun aCookIsAlsoEndedAfterTheAppStartedAgainInIt() {
        val c = cook(); c.hear(20.0); written()
        val again = cook(); again.hear(21.0, 1); again.end(); written()
        assertTrue(cook().state.value.points.isEmpty())
    }

    @Test fun aNewDayIsANewCook() {
        val c = cook(); c.hear(40.0); c.hear(41.0, 7 * 60)
        assertEquals(1, c.state.value.points.size)
    }

    @Test fun meatSwappedQuicklyStartsTheForecastOver() {
        val c = cook(); c.setGoal(60.0)
        for (i in 0..60) c.hear(30.0 + i / 2.0, 1)
        c.hear(6.0, 1)
        for (i in 0..6) c.hear(6.0 + i * .2, 1)
        val s = c.state.value
        assertTrue(s.points.size > 60)      // the graph keeps everything
        assertTrue("rate ${s.perHour}", s.perHour == null || s.perHour in 0..20)
    }

    @Test fun movingTheProbeTwiceLeavesOutBothTimes() {
        val c = cook(); repeat(5) { c.hear(50.0, 1) }
        repeat(2) { repeat(3) { c.hear(23.0, 0, 30) }; repeat(8) { c.hear(50.0, 0, 30) } }
        for (i in 0..20) { c.hear(50.0, 0, 30); assertEquals(0, c.state.value.perHour ?: 0) }
    }

    @Test fun aSpotThatIsntDoneIsNotRested() {
        for (ambient in listOf(100.0, 45.0)) {      // checked in the oven, or with the tray on the counter
            val c = cook(); c.setGoal(75.0); c.setLimits(Limits(80.0, 120.0, now)); now += 5_000
            c.go(70.0, 75.2, 10.0, 100.0); c.stopAlarm(); c.go(75.2, 76.0, 1.0, ambient); assertFalse(c.state.value.alarm.under)
            c.go(76.0, 68.0, .3, ambient); c.go(68.0, 67.5, 20.0, ambient)
            c.state.value.run { assertTrue(alarm.under); assertEquals("Not done here", after(this)); assertNull(note) }
            c.carryOn(); c.go(67.5, 74.9, 10.0, 100.0)
            c.state.value.run { assertFalse(alarm.done); assertFalse(alarm.ringing); assertEquals(75.0, goal!!, 0.0); assertNotNull(alarm.limits) }
            c.go(74.9, 75.0, .1, 100.0); assertEquals(Why.Target, c.state.value.alarm.why)
        }
    }

    @Test fun meatThatCoolsHasNotMoved() {
        val c = cook(); c.setGoal(55.0); now += 5_000; c.go(40.0, 55.0, 10.0, 90.0); c.stopAlarm()
        c.go(55.0, 57.0, 4.0, 60.0); c.go(57.0, 53.1, 6.0, 58.0); assertEquals(55.0, c.state.value.goal!!, 0.0)
        c.go(53.1, 52.0, 2.0, 57.0); assertNull(c.state.value.goal)
    }

    @Test fun oldNumbersAreNeverLive() {
        val c = cook(); c.hear(40.0); now += 61_000; c.tick()
        assertTrue(c.state.value.alarm.stale); assertNull(c.state.value.ready)
    }

    @Test fun loadsTheNewestCookAndSkipsDamage() {
        write("${now - 9_000_000}.csv", "${now - 9_000_000},50.0,100.0\n")
        write("${now - 60_000}.csv", "${now - 60_000},20.0,90.0\n\ngarbage\n${now - 55_000},20.1,90.0\n${now - 50_000},20")
        assertEquals(listOf(20.0, 20.1), cook().state.value.points.map { it.meat })
    }

    /** The first readings were "no value", so later ones went to a file of their own. */
    @Test fun aCookInTwoFilesIsShownWhole() {
        val a = now - 3_000_000
        write("$a.csv", "$a,-17.8,-17.8\n${a + 25_000},41.7,72.8\n${a + 1_900_000},50.4,74.3\n")
        write("${a + 25_000}.csv", "${a + 1_920_000},50.5,74.3\n${now - 5_000},55.4,75.5\n")
        write("${a - 90_000_000}.csv", "${a - 90_000_000},60.0,100.0\n")                   // yesterday's
        assertEquals(listOf(41.7, 50.4, 50.5, 55.4), cook().state.value.points.map { it.meat })
        cook().hear(56.0, 5); written()
        assertEquals(5, cook().state.value.points.size)
    }

    /** A cook can be spread over files, each named after the first reading of the one before it. */
    @Test fun aCookInManyFilesStaysWholeOverRestarts() {
        val a = now - 3_000_000
        write("$a.csv", "$a,-17.8,-17.8\n${a + 25_000},41.7,72.8\n${a + 900_000},45.0,74.0\n")
        write("${a + 25_000}.csv", "${a + 920_000},45.1,74.0\n${a + 1_900_000},50.4,74.3\n")
        write("${a + 920_000}.csv", "${a + 1_920_000},50.5,74.3\n${a + 2_500_000},53.0,75.0\n")
        write("${a + 1_920_000}.csv", "${a + 2_520_000},53.1,75.0\n${now - 5_000},55.4,75.5\n")
        val old = listOf(41.7, 45.0, 45.1, 50.4, 50.5, 53.0, 53.1, 55.4)
        for (i in 1..3) {
            val cook = cook()
            assertEquals(old + (1 until i).map { 55.4 + it }, cook.state.value.points.map { it.meat })
            cook.hear(55.4 + i, 1)
            written()
        }
        assertEquals(4, folder.root.listFiles()!!.count { it.extension == "csv" })
    }

    @Test fun aCookInTwoFilesStaysWholeWhenTheClockIsSetBack() {
        val a = now - 3_000_000
        write("$a.csv", "$a,41.7,72.8\n${a + 1_900_000},50.4,74.3\n")
        write("${a + 1_920_000}.csv", "${a + 1_920_000},50.5,74.3\n${now + 20_000},55.4,75.5\n")
        val whole = listOf(41.7, 50.4, 50.5, 55.4)
        assertEquals(whole, cook().state.value.points.map { it.meat })
        val again = cook()
        assertEquals(whole, again.state.value.points.map { it.meat })
        again.hear(56.0, 5); written()
        assertEquals(whole + 56.0, cook().state.value.points.map { it.meat })
    }

    @Test fun filesWithoutReadingsHideNothing() {
        val a = now - 3_000_000
        write("$a.csv", "$a,41.7,72.8\n${a + 900_000},45.0,74.0\n")
        write("${a + 910_000}.csv", "${a + 910_000},-17.8,-17.8\n")
        write("${a + 920_000}.csv", "${a + 920_000},45.1,74.0\n${now - 5_000},55.4,75.5\n")
        write("${now - 1_000}.csv", "")
        assertEquals(listOf(41.7, 45.0, 45.1, 55.4), cook().state.value.points.map { it.meat })
    }

    /** Done at 63, the probe cools in a file of its own, then new meat an hour later. */
    @Test fun theNextPieceOfMeatIsNotJoinedToTheLast() {
        val a = now - 12_000_000
        write("$a.csv", "$a,20.0,80.0\n${a + 6_000_000},63.0,80.0\n")
        write("${a + 6_100_000}.csv", "${a + 6_100_000},24.0,22.0\n${a + 6_200_000},23.0,22.0\n")
        write("${a + 9_800_000}.csv", "${a + 9_800_000},15.0,80.0\n${now - 5_000},30.0,80.0\n")
        assertEquals(listOf(15.0, 30.0), cook().state.value.points.map { it.meat })
    }

    @Test fun yesterdaysRingingAlarmDoesNotRingToday() {
        write("${now - 40_000_000}.csv", "${now - 40_000_000},60.0,100.0\n")
        store.value = Alarm.Saved(goal = 60.0, reached = true, watching = true)
        val c = cook(); now += 40_000; c.tick()
        assertFalse(c.state.value.alarm.ringing); assertNull(c.state.value.goal)
    }

    @Test fun aFileFromTheFutureDoesNotHideTheCook() {
        write("${now + 90_000_000}.csv", "${now + 90_000_000},50.0,100.0\n"); write("${now - 5_000}.csv", "${now - 5_000},44.0,100.0\n")
        assertEquals(44.0, cook().state.value.latest!!.meat, 0.0)
    }

    @Test fun yesterdaysCookIsNotShown() {
        write("${now - 80_000_000}.csv", "${now - 80_000_000},50.0,100.0\n")
        store.value = Alarm.Saved(goal = 60.0, watching = true)
        val c = cook(); now += 40_000; c.tick()
        assertNull(c.state.value.latest); assertFalse(c.state.value.alarm.ringing); assertEquals(60.0, c.state.value.goal!!, 0.0)
    }

    @Test fun clockSetBackKeepsTheCook() {
        write("${now + 3_000_000}.csv", "${now + 3_000_000},50.0,100.0\n")
        val c = cook(); c.hear(50.1, seconds = 6)
        assertEquals(2, c.state.value.points.size)
        now += 61_000; c.tick(); assertTrue(c.state.value.alarm.stale)
        assertEquals(1, folder.root.listFiles()!!.size)
    }

    @Test fun listensAsLongAsItMatters() {
        val hours = CookFiles.LONGEST_GAP; val c = cook()
        assertEquals(60_000L, patience(c.state.value))                                  // no target
        c.setGoal(60.0); assertEquals(hours, patience(c.state.value)); assertFalse(needed(c.state.value))
        now += 40_000; c.hear(44.0); assertTrue(needed(c.state.value))
        now += 70_000; c.tick(); assertTrue(needed(c.state.value))                      // ringing
        c.stopAlarm(); assertFalse(needed(c.state.value)); assertEquals(hours, patience(c.state.value))
        c.hear(60.0); assertTrue(needed(c.state.value))
        c.stopAlarm(); assertTrue(needed(c.state.value))                                // resting
        now += 70_000; c.tick(); assertFalse(needed(c.state.value))
        now += 600_000; c.tick(); assertNull(c.state.value.goal); assertEquals(60_000L, patience(c.state.value))
    }

    @Test fun rateNeedsFiveMinutes() {
        val c = cook(); c.hear(20.0); c.hear(20.5, 4)
        assertNull(c.state.value.perHour)
        c.hear(21.0, 2)
        assertEquals(10, c.state.value.perHour)
    }

    @Test fun words() {
        val noon = 1_800_014_400_000L.let { it - it % 86_400_000 + 43_200_000 }
        assertEquals("14:25", soon(noon + 8_640_000, noon, ZoneOffset.UTC))
        assertEquals("12:07", soon(noon + 440_000, noon, ZoneOffset.UTC))      // close by: to the minute
        assertEquals("01:00 tomorrow", soon(noon + 13 * 3_600_000, noon, ZoneOffset.UTC))
        assertEquals("60", goalText(60.0)); assertEquals("60.5", goalText(60.5))
        assertEquals("now", ago(9_000)); assertEquals("45 s ago", ago(45_000)); assertEquals("3 min ago", ago(180_000)); assertEquals("2 h ago", ago(7_200_000))
        val cold = List(400) { Reading(noon + it * 10_000L, 40.0 + it * .01, 50.0) }
        assertEquals("55 min", lasted(3_300_000)); assertEquals("6 h 5 min", lasted(21_900_000))
        assertEquals("Too early to say", forecastText(cold.take(18), 66.0, noon).value)
        assertEquals("Ready", forecastText(cold, 41.0, noon).value)
        val counter = List(120) { Reading(noon + it * 10_000L, if (it < 60) 20 + it * .5 else 50 - (it - 60) * .05, 40.0) }     // a steak that was taken out
        assertEquals("Not warming", forecastText(counter, 55.0, noon + 1_200_000).value)
        assertEquals(20.0 + 59 * .5, highest(counter.take(60) + List(4) { Reading(noon + 600_000 + it * 10_000L, 71.0, 40.0) }), .01)     // rinsed under the tap
        val still = List(60) { Reading(noon + it * 10_000L, 8.0, 90.0) }
        assertEquals("Too early to say", forecastText(still, 66.0, noon + 600_000).value)
        val probe = List(40) { Reading(noon + it * 10_000L, 15 + 6 * Math.exp(-it / 5.0), 60.0) }     // at room temperature, into colder meat
        assertEquals("Too early to say", forecastText(probe, 57.0, noon + 400_000).value)
        val brisket = List(1500) { Reading(noon + it * 10_000L, 5 + it * .04, 90.0) }
        assertEquals("Very roughly", forecastText(brisket, 80.0, noon + 15_000_000).label)      // it can still stall
        assertEquals("Ready around", forecastText(brisket, 70.0, noon + 15_000_000).label)
        fun label(n: Int, held: Boolean) = forecastText(brisket.take(n), 70.0, brisket[n - 1].time, held).label
        assertTrue((100..1500 step 20).any { label(it, false) == "Very roughly" && label(it, true) == "Ready around" })     // it doesn't flip back and forth
        assertEquals("Very roughly", forecastText(cold, 66.0, noon + 4_000_000).label)      // barely warmer than the meat: no exact time
    }

    private fun cook(goal: Double) = cook().apply { setGoal(goal); now += 5_000 }

    /** From [a] to [b] degrees in so many minutes, a reading every 5 seconds. Returns the notes that were told. */
    private fun Cook.go(a: Double, b: Double, minutes: Double, ambient: Double = 90.0): List<Note> {
        val told = ArrayList<Note>()
        val n = (minutes * 12).toInt()
        for (i in 1..n) {
            now += 5_000
            onReading(Reading(now, Math.round((a + (b - a) * i / n) * 10) / 10.0, ambient)); tick()
            state.value.note?.let { if (tell(it)) told += it }
        }
        return told
    }
    private val Cook.s get() = state.value

    @Test fun aStallIsToldOnce() {
        val c = cook(95.0)
        assertEquals(emptyList<Note>(), c.go(5.0, 66.0, 240.0)); assertEquals(listOf(Note.Stalled), c.go(66.0, 67.0, 90.0))
        assertEquals(Note.Stalled, c.s.note); assertEquals(emptyList<Note>(), c.go(67.0, 95.0, 300.0)); assertNull(c.s.note)
    }

    @Test fun noTalkOfWrappingForSmallerThings() {
        val c = cook(74.0)
        assertEquals(emptyList<Note>(), c.go(5.0, 66.0, 150.0) + c.go(66.0, 66.5, 90.0))
    }

    @Test fun aRoastHasRestedWhenItStopsRising() {
        val c = cook(55.0); c.go(5.0, 55.0, 80.0); assertEquals(Why.Target, c.s.alarm.why); c.stopAlarm()
        assertEquals(emptyList<Note>(), c.go(55.0, 59.0, 12.0, 28.0)); assertEquals(59.0, c.s.peak!!.meat, .01)
        assertEquals(listOf(Note.Rested), c.go(59.0, 57.0, 12.0, 26.0)); assertFalse(c.s.alarm.ringing)
        c.go(57.0, 52.0, 30.0, 25.0); assertNull(c.s.goal)
    }

    @Test fun aBrisketHasRestedAt65() {
        val c = cook(95.0); c.go(60.0, 95.0, 300.0); c.stopAlarm()
        assertEquals(emptyList<Note>(), c.go(95.0, 66.0, 200.0, 40.0)); assertEquals(listOf(Note.Rested), c.go(66.0, 64.0, 20.0, 40.0))
    }

    @Test fun pullingTheProbeIsNotResting() {
        val c = cook(55.0); c.go(5.0, 55.0, 80.0); c.stopAlarm()
        assertEquals(emptyList<Note>(), c.go(55.0, 25.0, 1.5, 24.0)); assertNull(c.s.goal)
    }

    @Test fun theSameMeatAfterWrappingKeepsItsHistory() {
        val c = cook(95.0); c.go(5.0, 70.0, 300.0)
        c.go(70.0, 24.0, 1.0, 23.0); c.go(24.0, 24.0, 8.0, 22.0); c.go(24.0, 69.0, .5, 50.0); c.go(69.0, 71.0, 15.0)
        assertTrue("rate ${c.s.perHour}", c.s.perHour!! in 0..20)
        while (folder.root.listFiles()!!.sumOf { it.readLines().size } < c.s.points.size) Thread.sleep(100)
        val again = cook()      // and over a restart
        assertEquals(c.s.perHour, again.s.perHour)
    }

    @Test fun aSecondSteakIsNotTheFirst() {
        val c = cook(55.0); c.go(5.0, 54.0, 10.0); c.go(54.0, 20.0, 1.0, 25.0); c.go(20.0, 6.0, .5, 25.0)
        c.go(6.0, 52.0, 9.0)
        assertTrue("rate ${c.s.perHour}", c.s.perHour!! > 200)
    }

    @Test fun oneTouchOfTheGrateIsNotTheTarget() {
        val c = cook(93.0); c.go(60.0, 73.0, 60.0); c.go(94.0, 94.0, 5.0 / 60); assertFalse(c.s.alarm.ringing)
        c.go(73.0, 74.0, 10.0); assertFalse(c.s.alarm.ringing)
    }
}
