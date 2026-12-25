package dev.samurai.thermo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app must give the same forecast as the web page. forecasts.csv was scored by the page's code, see forecast/train/cases.js. */
class ForecastTest {
    private class Case(val goal: Double, val state: String, val answers: List<Double>) { val points = ArrayList<Reading>() }

    private val cases = ArrayList<Case>().apply {
        ForecastTest::class.java.getResource("/forecasts.csv")!!.readText().trim().lines().forEach { line ->
            val c = line.split(",")
            if (c[0] == "case") add(Case(c[1].toDouble(), c[2], c.drop(3).map(String::toDouble)))
            else last().points += Reading(Math.round(c[0].toDouble() * 60_000), c[1].toDouble(), c[2].toDouble())
        }
    }
    private fun Case.minutes(time: Long) = (time - points.last().time) / 60_000.0

    @Test fun agreesWithTheWebPage() {
        assertTrue(cases.size >= 20)
        cases.forEachIndexed { i, c ->
            when (val r = Forecast.run(c.points, c.goal)) {
                Forecast.Early -> assertEquals("case $i", "early", c.state)
                Forecast.Done -> assertEquals("case $i", "done", c.state)
                is Forecast.Estimate -> {
                    assertEquals("case $i", "ok", c.state)
                    val (low, mid, high) = c.answers
                    for ((page, app) in listOf(low to r.low, mid to r.mid, high to r.high)) assertEquals("case $i", page, c.minutes(app), .02 + page * .001)
                }
            }
        }
    }

    @Test fun thePathRunsFromTheNewestReadingToTheTarget() {
        val drawn = cases.mapNotNull { c -> (Forecast.run(c.points, c.goal) as? Forecast.Estimate)?.let { c to it } }
        assertTrue(drawn.size >= 15)
        for ((c, r) in drawn) {
            assertEquals(c.points.last().time to c.points.last().meat, r.path.first())
            assertEquals(r.mid to c.goal, r.path.last())
            assertTrue(r.path.zipWithNext().all { (a, b) -> a.first <= b.first && a.second < b.second })
            assertTrue(r.low <= r.mid && r.mid <= r.high)
        }
    }
}
