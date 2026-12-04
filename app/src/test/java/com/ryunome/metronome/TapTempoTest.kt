package com.ryunome.metronome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapTempoTest {
    private fun ms(value: Long) = value * 1_000_000L
    private fun assertRate(expected: Double, actual: Double?) = assertEquals(expected, actual!!, .001)

    @Test fun alternatingHandsHaveIndependentRates() {
        val tempo = TapTempo()
        repeat(12) { index ->
            tempo.record(if (index % 2 == 0) Hand.LEFT else Hand.RIGHT, ms(index * 125L))
        }
        val rates = tempo.rates(ms(1375))
        assertRate(480.0, rates.total)
        assertRate(240.0, rates.left)
        assertRate(240.0, rates.right)
    }

    @Test fun singleHandAtHighSpeedIsNotCapped() {
        val tempo = TapTempo()
        tempo.record(Hand.RIGHT, 50_100_000)
        tempo.record(Hand.RIGHT, 50_600_000)
        val rates = tempo.rates(51_000_000)
        assertRate(120_000.0, rates.total)
        assertRate(120_000.0, rates.right)
        assertNull(rates.left)
    }

    @Test fun simultaneousPointersCountWithoutDividingByZero() {
        val tempo = TapTempo()
        tempo.record(Hand.LEFT, ms(100))
        tempo.record(Hand.RIGHT, ms(100))
        assertEquals(TapRates(null, null, null), tempo.rates(ms(100)))
        tempo.record(Hand.RIGHT, ms(600))
        tempo.record(Hand.LEFT, ms(600))
        val rates = tempo.rates(ms(600))
        assertRate(240.0, rates.total)
        assertRate(120.0, rates.left)
        assertRate(120.0, rates.right)
    }

    @Test fun changingWindowUsesLatestIntervalsIncludingAGroupAtItsBoundary() {
        val tempo = TapTempo()
        tempo.record(Hand.LEFT, ms(0))
        tempo.record(Hand.RIGHT, ms(0))
        tempo.record(Hand.LEFT, ms(600))
        tempo.record(Hand.LEFT, ms(800))
        val rates = tempo.rates(ms(800))
        assertRate(225.0, rates.total)
        assertRate(150.0, rates.left)
        tempo.windowSize = 2
        assertRate(240.0, tempo.rates(ms(800)).total)
    }

    @Test fun defaultWindowKeepsOnlyEightMostRecentIntervals() {
        val tempo = TapTempo()
        tempo.record(Hand.LEFT, 0)
        repeat(9) { tempo.record(Hand.LEFT, ms(1000 + it * 250L)) }
        assertRate(240.0, tempo.rates(ms(3000)).total)
    }

    @Test fun inactivityExpiresEachStreamAndStartsAnew() {
        val tempo = TapTempo()
        tempo.record(Hand.LEFT, ms(0))
        tempo.record(Hand.LEFT, ms(400))
        tempo.record(Hand.RIGHT, ms(2900))
        tempo.record(Hand.RIGHT, ms(3400))
        val rates = tempo.rates(ms(3900))
        assertNull(rates.left)
        assertRate(120.0, rates.right)
        tempo.record(Hand.LEFT, ms(4000))
        assertNull(tempo.rates(ms(4000)).left)
        assertEquals(TapRates(null, null, null), tempo.rates(ms(7500)))
        tempo.record(Hand.RIGHT, ms(7550))
        assertNull(tempo.rates(ms(7550)).total)
    }
}
