package com.alananasss.kittytune.data.cover

import org.junit.Assert.*
import org.junit.Test

class BlackBarsTest {
    private val lit = 120

    /** A 320x180 picture with bars of these sizes; [light] is the picture between them. */
    private fun BlackBars.picture(sides: Int, ends: Int, light: (x: Int, y: Int) -> Int = { _, _ -> lit }) =
        look(320, 180) { x, y -> if (x < sides || x >= 320 - sides || y < ends || y >= 180 - ends) 0 else light(x, y) }

    private fun assertBars(sides: Float, ends: Float, bars: Bars) {
        assertEquals(sides, bars.sides, 0.006f)
        assertEquals(ends, bars.ends, 0.006f)
    }

    @Test fun `the bars of a 4 by 3 video are found after a few pictures`() {
        val finder = BlackBars()
        assertEquals(Bars.None, finder.picture(40, 0))
        repeat(5) { finder.picture(40, 0) }
        assertBars(0.125f, 0f, finder.picture(40, 0))
    }

    @Test fun `the bars of a widescreen video are found`() {
        val finder = BlackBars()
        repeat(6) { finder.picture(0, 23) }
        assertBars(0f, 23 / 180f, finder.picture(0, 23))
    }

    @Test fun `a video without bars is left alone`() {
        val finder = BlackBars()
        repeat(20) { assertEquals(Bars.None, finder.picture(0, 0)) }
    }

    @Test fun `black pictures and small titles say nothing`() {
        val finder = BlackBars()
        repeat(20) { finder.picture(0, 0) { _, _ -> 0 } }
        repeat(20) { finder.picture(0, 0) { x, y -> if (x in 70..250 && y in 85..95) 255 else 0 } }
        assertEquals(Bars.None, finder.picture(0, 0) { _, _ -> 0 })
    }

    @Test fun `dark edges that move are not bars`() {
        val finder = BlackBars()
        repeat(20) { i -> assertEquals(Bars.None, finder.picture(20 + i * 7 % 50, 0)) }
    }

    @Test fun `a picture inside the bars gives them back for a while`() {
        val finder = BlackBars()
        repeat(8) { finder.picture(40, 0) }
        finder.picture(0, 0)
        assertEquals(Bars.None, finder.picture(0, 0))
        repeat(10) { assertEquals(Bars.None, finder.picture(40, 0)) }
        repeat(10) { finder.picture(40, 0) }
        assertBars(0.125f, 0f, finder.picture(40, 0))
    }

    @Test fun `dark scenes do not take the bars away`() {
        val finder = BlackBars()
        repeat(8) { finder.picture(40, 0) }
        repeat(30) { i -> assertBars(0.125f, 0f, finder.picture(40 + i * 7 % 30, 0) { x, _ -> if (x % 60 < 8) lit else 0 }) }
    }

    @Test fun `a night scene shows its bars too, only later`() {
        val finder = BlackBars()
        val lamps = { x: Int, _: Int -> if (x % 48 < 8) lit else 0 }
        repeat(5) { assertEquals(Bars.None, finder.picture(0, 23, lamps)) }
        repeat(15) { finder.picture(0, 23, lamps) }
        assertBars(0f, 23 / 180f, finder.picture(0, 23, lamps))
    }
}
