package dev.samurai.thermo

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodsTest {
    /** 600 wide, so each animal is 100: beef, lamb, pork, chicken, fish, mince. The icons are 100 high, a line in the list 40. */
    private val picker = Picker().apply { icons = 100f; room = 240f; tallest = 40f; start() }
    private fun at(x: Int, y: Int) = picker.point(Offset(x.toFloat(), y.toFloat()), 600f, 8f)

    @Test fun theIconGivesTheUsualWay() {
        at(50, 50); assertEquals("Beef, medium rare", picker.words); assertEquals(55.0, picker.picked!!.goal, .0)
        at(350, 50); assertEquals("Chicken", picker.words); assertEquals(75.0, picker.picked!!.goal, .0)
    }

    @Test fun downTheListTheAnimalStays() {
        at(50, 50); at(550, 185); assertEquals("Beef, medium", picker.words)
        at(300, 2000); assertEquals("Beef, brisket", picker.words)
        at(300, 50); assertEquals("Chicken", picker.words)
    }

    @Test fun oneTemperatureHasNoList() { at(550, 50); at(550, 300); assertEquals("Mince", picker.words) }

    @Test fun aFastFingerSkipsTheIcons() { at(250, 260); assertEquals("Pork, juicy", picker.words) }

    @Test fun backOnTheWheelNothingIsPicked() {
        assertTrue(at(50, 50)); assertFalse(at(50, 0)); assertNull(picker.words); assertTrue(picker.away)
    }

    @Test fun withoutRoomThereIsOnlyTheWheel() { picker.room = 0f; assertFalse(at(50, 50)) }

    @Test fun aLongListGetsNarrowerLines() {
        Settings.keep(listOf(Food("Beef", "cow", List(8) { Way("$it", 50.0 + it) })))
        at(50, 50); at(50, 100 + 5 * 30 + 1); assertEquals("Beef, 5", picker.words)
    }

    @Test fun foodsWithoutTemperaturesAreLeftOut() {
        Settings.keep(listOf(Food("Empty", "pig", emptyList()), Food("", "duck", listOf(Way("", 57.0)))))
        at(50, 50); assertEquals("Duck", picker.words)
        Settings.keep(emptyList()); assertFalse(at(50, 50))
    }

    @Test fun savedFoodsComeBack() {
        assertEquals(FOODS, Settings.read(Settings.write(FOODS)))
        val own = listOf(Food("My\tlamb\n", "gone", listOf(Way("Tender", 90.0), Way("Pink", 56.5, 0xFF336699.toInt())), usual = 0))
        assertEquals(listOf(Food("My lamb ", "gone", listOf(Way("Pink", 56.5, 0xFF336699.toInt()), Way("Tender", 90.0)), usual = 1)), Settings.read(Settings.write(own)))
        assertEquals("Steak", own[0].symbol.name); assertEquals(emptyList<Food>(), Settings.read(Settings.write(emptyList())))
    }

    @Test fun theListsGoFromLessToMoreDone() {
        for (f in FOODS) assertEquals(f, f.sorted())
        for (name in listOf("Chicken", "Mince")) assertEquals(listOf(75.0), FOODS.first { it.name == name }.ways.map { it.goal })
    }

    @Test fun fahrenheit() {
        Settings.use(fahrenheit = true)
        assertEquals("145.4", degrees(63.0)); assertEquals("145", whole(63.0)); assertEquals("18.0", apart(10.0))
        assertEquals("145", goalText(step(63.0))); assertEquals("146", goalText(step(63.0, 1)))
        for (f in 34..212) assertEquals("$f", goalText(inside(f.toDouble())))
        assertEquals(step(63.0), step(step(63.0, 1), -1), .0)
    }

    @Test fun oneUpOrDownFromANumberInBetween() {
        assertEquals(61.0, next(60.5, 1), 1e-9); assertEquals(60.0, next(60.5, -1), 1e-9); assertEquals(61.0, next(60.0, 1), 1e-9); assertEquals(55.0, next(60.0, -5), 1e-9)
        Settings.use(fahrenheit = true)
        assertEquals("126", goalText(next(52.0, 1))); assertEquals("125", goalText(next(52.0, -1)))     // 125.6
        for (f in 40..200) { assertEquals("${f + 1}", goalText(next(inside(f.toDouble()), 1))); assertEquals("${f - 1}", goalText(next(inside(f.toDouble()), -1))) }
    }

    @Test fun namesInCapitalsStayInCapitals() {
        Settings.keep(listOf(Food("Pork", "pig", listOf(Way("BBQ", 90.0))), Food("Beef", "cow", listOf(Way("Medium rare", 55.0)))))
        at(10, 50); assertEquals("Pork, BBQ", picker.words); at(500, 50); assertEquals("Beef, medium rare", picker.words)
    }

    @org.junit.After fun reset() { Settings.keep(FOODS); Settings.use(fahrenheit = false) }
}
