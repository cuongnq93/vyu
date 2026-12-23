package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.TextScale
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class TextScaleTest {
    @Test fun fiveDetents() = assertEquals(listOf(0.5, 0.75, 1.0, 1.25, 1.5), TextScale.DETENTS)

    @Test fun noScaleReadsAsOneTimes() {
        assertEquals(2, TextScale.index(null))
        assertEquals("1×", TextScale.label(null))
    }

    @Test fun eachDetentIsItsOwnIndex() = TextScale.DETENTS.forEachIndexed { i, s -> assertEquals(i, TextScale.index(s)) }

    @Test fun aScaleBetweenDetentsTakesTheNearest() {
        assertEquals(3, TextScale.index(1.3))
        assertEquals(1, TextScale.index(0.7))
        assertEquals(4, TextScale.index(3.0))
        assertEquals(0, TextScale.index(0.1))
    }

    @Test fun labelsDropTrailingZeros() =
        assertEquals(listOf("0.5×", "0.75×", "1×", "1.25×", "1.5×"), TextScale.DETENTS.map { TextScale.label(it) })

    @Test fun labelsKeepTheDotInEveryLocale() {
        val saved = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            assertEquals("0.75×", TextScale.label(0.75))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test fun aDragMovesADetentAStep() {
        assertEquals(2, TextScale.detent(2, 0f, 63f))
        assertEquals(2, TextScale.detent(2, 25f, 63f))
        assertEquals(3, TextScale.detent(2, 40f, 63f))
        assertEquals(4, TextScale.detent(2, 139f, 63f))
        assertEquals(1, TextScale.detent(2, -40f, 63f))
    }

    @Test fun aDragStopsAtTheEnds() {
        assertEquals(4, TextScale.detent(2, 1000f, 63f))
        assertEquals(0, TextScale.detent(1, -1000f, 63f))
    }

    @Test fun noStepNoMove() = assertEquals(3, TextScale.detent(3, 50f, 0f))
}
