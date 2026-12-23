package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.HeldModifiers
import io.github.cuongnq93.vyu.protocol.input.ModState
import io.github.cuongnq93.vyu.protocol.input.ModifierLatch
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.COMMAND
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.SHIFT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** design/android/components/ModifierKey.md: a tap latches, a double tap locks, a tap on a locked one lets go. */
class ModifierLatchTest {
    @Test fun aTapLatches() {
        val m = ModifierLatch().tapped(COMMAND, 1_000)
        assertEquals(ModState.LATCHED, m.state(COMMAND))
        assertEquals(COMMAND, m.active)
    }

    @Test fun aSecondTapWithin300msLocks() {
        val m = ModifierLatch().tapped(COMMAND, 1_000).tapped(COMMAND, 1_300)
        assertEquals(ModState.LOCKED, m.state(COMMAND))
        assertEquals(COMMAND, m.active)
    }

    @Test fun aSecondTapLaterLetsGo() {
        val m = ModifierLatch().tapped(COMMAND, 1_000).tapped(COMMAND, 1_301)
        assertEquals(ModState.OFF, m.state(COMMAND))
        assertEquals(0L, m.active)
    }

    @Test fun aTapOnALockedOneLetsGo() {
        val m = ModifierLatch().tapped(COMMAND, 0).tapped(COMMAND, 100).tapped(COMMAND, 5_000)
        assertEquals(ModState.OFF, m.state(COMMAND))
    }

    @Test fun aThirdQuickTapAfterALockLetsGoToo() {
        val m = ModifierLatch().tapped(COMMAND, 0).tapped(COMMAND, 100).tapped(COMMAND, 200)
        assertEquals(ModState.OFF, m.state(COMMAND))
    }

    @Test fun spendingLetsTheLatchedGoAndKeepsTheLocked() {
        val m = ModifierLatch().tapped(SHIFT, 0).tapped(COMMAND, 0).tapped(COMMAND, 100).spent()
        assertEquals(ModState.OFF, m.state(SHIFT))
        assertEquals(ModState.LOCKED, m.state(COMMAND))
        assertEquals(COMMAND, m.active)
    }

    @Test fun afterSpendingATapLatchesAgainNotLocks() {
        val m = ModifierLatch().tapped(SHIFT, 0).spent().tapped(SHIFT, 100)
        assertEquals(ModState.LATCHED, m.state(SHIFT))
    }

    @Test fun modifiersAreIndependent() {
        val m = ModifierLatch().tapped(SHIFT, 0).tapped(COMMAND, 50)
        assertEquals(ModState.LATCHED, m.state(SHIFT))
        assertEquals(ModState.LATCHED, m.state(COMMAND))
        assertEquals(SHIFT or COMMAND, m.active)
    }

    @Test fun clearedIsAllOff() = assertEquals(ModifierLatch(), ModifierLatch().tapped(SHIFT, 0).tapped(COMMAND, 0).tapped(COMMAND, 10).cleared())

    @Test fun aHeldModifierWithNoOtherKeyIsATap() {
        val h = HeldModifiers()
        h.pressed("lcommand", COMMAND)
        assertEquals(COMMAND, h.flags)
        assertTrue(h.released("lcommand"))
        assertEquals(0L, h.flags)
    }

    @Test fun aHeldModifierUsedForAChordIsNoTap() {
        val h = HeldModifiers()
        h.pressed("lcommand", COMMAND)
        assertEquals(COMMAND, h.otherKey())
        assertFalse(h.released("lcommand"))
    }

    @Test fun twoHeldModifiersBothJoinTheChord() {
        val h = HeldModifiers()
        h.pressed("lshift", SHIFT)
        h.pressed("rcommand", COMMAND)
        assertEquals(SHIFT or COMMAND, h.otherKey())
        assertFalse(h.released("lshift"))
        assertFalse(h.released("rcommand"))
    }

    @Test fun releasingAKeyNeverPressedIsNoTap() = assertFalse(HeldModifiers().released("lshift"))

    @Test fun clearForgetsEveryFinger() {
        val h = HeldModifiers()
        h.pressed("lshift", SHIFT)
        h.clear()
        assertEquals(0L, h.flags)
        assertFalse(h.released("lshift"))
    }
}
