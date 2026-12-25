package dev.samurai.thermo

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodsTest {
    /** 600 wide, so each animal is 100: beef, lamb, pork, chicken, fish, mince. The icons are 100 high, a line in the list 40. */
    private val picker = Picker().apply { icons = 100f; step = 40f; start() }
    private fun at(x: Int, y: Int) = picker.point(Offset(x.toFloat(), y.toFloat()), 600f, 8f)

    @Test fun theIconGivesTheUsualWay() {
        at(50, 50); assertEquals("Beef, medium rare", picker.words); assertEquals(55, picker.picked!!.goal)
        at(350, 50); assertEquals("Chicken", picker.words); assertEquals(75, picker.picked!!.goal)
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

    @Test fun withoutRoomThereIsOnlyTheWheel() { picker.step = 0f; assertFalse(at(50, 50)) }

    @Test fun theListsGoFromLessToMoreDone() {
        for (f in FOODS) assertEquals(f.ways.map { it.goal }.sorted(), f.ways.map { it.goal })
        for (name in listOf("Chicken", "Mince")) assertEquals(listOf(75), FOODS.first { it.name == name }.ways.map { it.goal })
    }
}
