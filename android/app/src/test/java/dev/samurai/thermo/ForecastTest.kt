package dev.samurai.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app must give the same forecast as the web page. forecasts.csv was scored by the web page. */
class ForecastTest {
    private class Case(val goal: Double, val state: String, val times: List<String>) { val points = ArrayList<Reading>() }

    private val cases = ArrayList<Case>().apply {
        ForecastTest::class.java.getResource("/forecasts.csv")!!.readText().trim().lines().forEach { line ->
            val c = line.split(",")
            if (c[0] == "case") add(Case(c[1].toDouble(), c[2], c.drop(3)))
            else last().points += Reading(Math.round(c[0].toDouble() * 1000), c[1].toDouble(), c[2].toDouble())
        }
    }

    @Test fun agreesWithTheWebPage() {
        assertTrue(cases.size >= 10)
        cases.forEachIndexed { i, c ->
            when (val r = Forecast.run(c.points, c.goal)) {
                Forecast.Early -> assertEquals("case $i", "early", c.state)
                Forecast.Done -> assertEquals("case $i", "done", c.state)
                is Forecast.Estimate -> {
                    assertEquals("case $i", "ok", c.state)
                    listOf(r.low, r.mid, r.high).zip(c.times).forEach { (mine, web) ->
                        if (web == "never") assertNull("case $i", mine)
                        else assertEquals("case $i", web.toDouble(), mine!! / 1000.0, 1.0)
                    }
                }
            }
        }
    }

    @Test fun thePathRunsFromTheNewestReadingToTheTarget() {
        var drawn = 0
        for (c in cases) {
            val r = Forecast.run(c.points, c.goal) as? Forecast.Estimate ?: continue
            if (r.mid == null) { assertTrue(r.path.isEmpty()); continue }
            drawn++
            assertEquals(c.points.last().time, r.path.first().first)
            assertEquals(c.points.last().meat, r.path.first().second, 1.0)
            assertEquals(r.mid to c.goal, r.path.last())
            assertTrue(r.path.zipWithNext().all { (a, b) -> a.first < b.first })
            assertTrue(r.path.dropLast(1).all { it.second in c.points.last().meat - 3..c.goal })
        }
        assertTrue(drawn >= 5)
    }

    @Test fun surfacesTheHeatNeeded() {
        val flat = List(400) { Reading(it * 10_000L, 40.0 + it * .01, 50.0) }
        val r = Forecast.run(flat, 66.0) as Forecast.Estimate
        assertNull(r.mid); assertEquals(50.0, r.airNow, .01); assertEquals(0.0, r.slope, .001)
    }
}
