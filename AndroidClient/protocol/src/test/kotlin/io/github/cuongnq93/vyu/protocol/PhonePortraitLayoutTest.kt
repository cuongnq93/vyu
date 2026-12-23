package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.PhonePortraitLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PhonePortraitLayout, as iOS's Tests/checks/phone-portrait pins PhonePortraitLayout.swift: the
 * iPhones' numbers are that check's table (each phone's screen less its top inset), and the Nokia 5.4
 * held upright is 411 dp wide and 867 dp under a 24 dp cutout.
 */
class PhonePortraitLayoutTest {
    private fun assertRect(what: String, left: Float, top: Float, width: Float, height: Float, r: LayoutRect) {
        assertEquals("$what left", left, r.left, 0.01f)
        assertEquals("$what top", top, r.top, 0.01f)
        assertEquals("$what width", width, r.width, 0.01f)
        assertEquals("$what height", height, r.height, 0.01f)
    }

    /** [count] equal parts of a row from 14 dp, each [each] wide, 8 apart. */
    private fun assertSplit(what: String, parts: List<LayoutRect>, count: Int, each: Float, top: Float, height: Float) {
        assertEquals("$what count", count, parts.size)
        parts.forEachIndexed { i, r -> assertRect("$what $i", 14f + i * (each + 8f), top, each, height, r) }
    }

    /** One row of iOS's table: the picture's height, row 1's top and a button's width, the strip's top, row 3's top and a cap's width, the trackpad's height, the panel's room. */
    private fun assertPhone(
        width: Float, height: Float, picture: Float, row1: Float, button: Float,
        strip: Float, keys: Float, cap: Float, trackpad: Float, panel: Float,
    ) {
        val l = PhonePortraitLayout(width, height)
        assertRect("picture", 8f, 8f, width - 16f, picture, l.picture)
        assertRect("row 1", 14f, row1, width - 28f, 50f, l.row1)
        assertSplit("buttons", l.buttons, 5, button, row1, 50f)
        assertRect("strip", 6f, strip, width - 12f, 62f, l.strip)
        assertRect("keys", 14f, keys, width - 28f, 44f, l.keys)
        assertSplit("caps", l.caps, 6, cap, keys, 44f)
        assertRect("trackpad", 14f, keys + 54f, width - 28f, trackpad, l.trackpad)
        assertEquals("the trackpad ends 16 dp above the bottom", height - 16f, l.trackpad.bottom, 0.01f)
        assertRect("panel", 14f, row1 + 58f, width - 28f, panel, l.panel)
    }

    @Test fun theNokiaHeldUpright() = assertPhone(
        411f, 867f, picture = 246f, row1 = 278f, button = 70.2f, strip = 344f, keys = 416f, cap = 343f / 6, trackpad = 381f, panel = 515f,
    )

    @Test fun anIphone18ProMax() = assertPhone(440f, 894f, 265f, 297f, 76f, 363f, 435f, 62f, 389f, 523f)

    @Test fun anIphone18Pro() = assertPhone(402f, 812f, 241f, 273f, 68.4f, 339f, 411f, 334f / 6, 331f, 465f)

    @Test fun anIphone15Pro() = assertPhone(393f, 793f, 235f, 267f, 66.6f, 333f, 405f, 325f / 6, 318f, 452f)

    @Test fun anIphoneSe() = assertPhone(375f, 647f, 224f, 256f, 63f, 322f, 394f, 307f / 6, 183f, 317f)

    /** The approved mockup: 24 dp from the picture to the buttons, 22 from the buttons to the thumbnails (6 dp into the strip). */
    @Test fun theMockupsRhythm() {
        val l = PhonePortraitLayout(440f, 894f)
        assertEquals(24f, l.row1.top - l.picture.bottom, 0.01f)
        assertEquals(22f, l.strip.top + 6f - l.row1.bottom, 0.01f)
    }

    @Test fun aShortScreenKeeps120OfTrackpad() {
        val l = PhonePortraitLayout(411f, 460f)
        assertEquals(100f, l.picture.height, 0.01f)
        assertEquals(120f, l.trackpad.height, 0.01f)
    }

    @Test fun aTinyScreenHasNothingNegative() {
        val l = PhonePortraitLayout(50f, 100f)
        for (r in listOf(l.picture, l.row1, l.strip, l.keys, l.trackpad, l.panel) + l.buttons + l.caps + l.dim) {
            assertTrue("$r", r.width >= 0f && r.height >= 0f)
        }
    }

    @Test fun theTrackpadsSpanIsItsWidthOver1_6() = assertEquals(383f / 1.6f, PhonePortraitLayout(411f, 867f).trackpadSpan, 0.01f)

    /** A panel's tap catcher: above and below row 1's buttons, never on them. */
    @Test fun theDimLeavesRow1Live() = assertEquals(
        listOf(LayoutRect(0f, 0f, 411f, 278f), LayoutRect(0f, 328f, 411f, 539f)),
        PhonePortraitLayout(411f, 867f).dim,
    )
}
