package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialCostsTest {
    private fun keyboard(): Map<Char, LetterKeyRect> = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").flatMapIndexed { row, text ->
        text.mapIndexed { col, key -> key to LetterKeyRect(col * 40f + row * 8f, row * 60f, 40f, 60f) }
    }.toMap()

    private fun centerOf(letter: Char) = keyboard().getValue(letter).let { it.x + it.width / 2f to it.y + it.height / 2f }

    @Test fun sigmaControlsBothNormalizedSpreadAndRelativeDecoderPenaltyAtEveryStep() {
        val keys = keyboard()
        val (x, y) = centerOf('h')
        assertEquals(0.45f, SpatialCosts.SIGMA, 0f)
        assertEquals(SpatialCosts.costs(x, y, 'h', keys, 0.45f), SpatialCosts.costs(x, y, 'h', keys))
        var previousPeak = 1.01f
        for (step in 10..100) {
            val sigma = step / 100f
            val probability = SpatialCosts.distribution(x, y, keys, sigma)
            assertEquals(1f, probability.values.sum(), 1e-5f)
            val peak = probability.getValue('h')
            assertTrue(peak <= previousPeak)
            previousPeak = peak
            val expected = -0.5 / (sigma.toDouble() * sigma)
            assertEquals(expected, kotlin.math.ln(probability.getValue('g').toDouble() / peak), 1e-5)
            val costs = SpatialCosts.costs(x, y, 'h', keys, sigma)
            assertEquals(expected.toFloat().coerceAtLeast(-SpatialCosts.CAP), costs.getValue('g'), 1e-5f)
            assertNull(costs['p'])
        }
    }

    @Test fun changingSigmaDoesNotRewriteQueuedTapsOrEarlierCompositionRecords() {
        val keys = keyboard()
        val (x, y) = centerOf('h')
        SpatialTaps.clear()
        try {
            SpatialTaps.offer('h', x, y, keys, 0.10f)
            SpatialTaps.offer('h', x, y, keys, 1f)
            val log = SpatialInputLog()
            val first = log.beforeAppend('h', checkNotNull(SpatialTaps.poll('h')))
            assertTrue(first.contains("g=-4.6052"))
            assertEquals(first, log.afterInput("h"))
            val next = log.beforeAppend('h', checkNotNull(SpatialTaps.poll('h')))
            assertEquals(first, next.substringBefore(';'))
            assertTrue(next.substringAfter(';').contains("g=-0.5000"))
            assertEquals(next, log.afterInput("hh"))
            assertEquals(first, log.afterInput("h"))
            assertNull(SpatialTaps.poll('h'))
        } finally {
            SpatialTaps.clear()
        }
    }

    @Test fun centerOfHIsNotACheapReadingOfG() {
        val (x, y) = centerOf('h')
        val cost = SpatialCosts.costs(x, y, 'h', keyboard()).getValue('g')
        assertTrue("center penalty $cost", cost <= SpatialCosts.CHEAP_LIMIT)
        assertTrue(cost >= -SpatialCosts.CAP - 0.01f)
    }

    @Test fun touchOnTheGSideOfHIsACheapReadingOfG() {
        val h = keyboard().getValue('h')
        val cost = SpatialCosts.costs(h.x + h.width * 0.15f, h.y + h.height / 2f, 'h', keyboard()).getValue('g')
        assertTrue("boundary penalty $cost", cost > SpatialCosts.CHEAP_LIMIT)
        assertTrue(cost < 0f)
    }

    @Test fun theReadingBecomesMoreLikelyAsTheTouchMovesTowardIt() {
        val h = keyboard().getValue('h')
        val y = h.y + h.height / 2f
        fun costAt(fractionFromCenter: Float) = SpatialCosts.costs(
            h.x + h.width * (0.5f + fractionFromCenter), y, 'h', keyboard()).getValue('g')
        val nearH = costAt(0.4f)
        val middle = costAt(0.1f)
        val nearG = costAt(-0.3f)
        assertTrue("$nearH $middle $nearG", nearH < middle && middle < nearG)
        assertTrue(middle < 0f)
    }

    @Test fun distantKeysAreNotCandidates() {
        val (x, y) = centerOf('h')
        val costs = SpatialCosts.costs(x, y, 'h', keyboard())
        assertNull(costs['p'])
        assertNull(costs['h'])
    }

    @Test fun theHighestDensityLetterIsWhatTheTouchTypes() {
        val (hx, hy) = centerOf('h')
        assertEquals('h', SpatialCosts.pick(hx, hy, keyboard()))
        val g = keyboard().getValue('g')
        assertEquals('g', SpatialCosts.pick(g.x + g.width / 2f, g.y + g.height / 2f, keyboard()))
        val (gx, gy) = centerOf('g')
        val between = (hx + gx) / 2f
        // A touch past the midpoint reads as the other letter, even though the finger never left the
        // h cell: there are no key boundaries in the field.
        assertEquals('g', SpatialCosts.pick(between - 2f, hy, keyboard()))
        assertEquals('h', SpatialCosts.pick(gx + (hx - gx) * 0.6f, gy, keyboard()))
    }

    @Test fun distributionSumsToOneAndPeaksAtTheTouchedLetter() {
        val (x, y) = centerOf('h')
        val distribution = SpatialCosts.distribution(x, y, keyboard())
        assertEquals(1f, distribution.values.sum(), 1e-4f)
        assertEquals('h', distribution.maxByOrNull { it.value }?.key)
        assertTrue(distribution.getValue('h') > distribution.getValue('g'))
    }

    @Test fun encodeKeepsOneFieldPerCharacter() {
        val records = listOf(emptyMap(), emptyMap(), mapOf('g' to -0.4f, 'n' to -2.1f))
        assertEquals(";;g=-0.4000,n=-2.1000", SpatialCosts.encode(records))
        assertEquals("", SpatialCosts.encode(listOf(emptyMap(), emptyMap())))
    }

    @Test fun logAdoptsThePredictedSpellingAndRebuildsAfterAShorterOne() {
        val log = SpatialInputLog()
        assertEquals("g=-0.4000", log.beforeAppend('h', mapOf('g' to -0.4f)))
        assertEquals("g=-0.4000", log.afterInput("h"))
        // Backspace (no touch prediction) trims the records with the spelling.
        assertEquals("", log.afterInput(""))
        assertEquals("n=-1.2000", log.beforeAppend('h', mapOf('n' to -1.2f)))
        assertEquals("n=-1.2000", log.afterInput("h"))
        assertEquals("", log.afterInput(""))
    }

    @Test fun logStopsFeedingCostsWhenTheEngineRewritesTheLetters() {
        val log = SpatialInputLog()
        assertEquals("", log.beforeAppend('k', emptyMap()))
        assertEquals("", log.afterInput("k"))
        // Japanese romaji: the second k becomes っ, so the input is longer than the typed letters.
        assertEquals(";g=-0.4000", log.beforeAppend('k', mapOf('g' to -0.4f)))
        assertEquals("", log.afterInput("xtsuk"))
        // The rest of the composition keeps Rime's word model alone.
        assertEquals("", log.beforeAppend('o', mapOf('l' to -0.4f)))
        assertEquals("", log.afterInput("xtsuko"))
        assertEquals("", log.afterInput(""))
    }
}
