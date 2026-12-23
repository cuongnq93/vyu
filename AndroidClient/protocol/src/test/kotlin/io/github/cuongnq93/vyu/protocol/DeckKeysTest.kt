package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.DeckFeedback
import io.github.cuongnq93.vyu.protocol.input.DeckKeys
import io.github.cuongnq93.vyu.protocol.input.DeckTarget
import io.github.cuongnq93.vyu.protocol.input.MacKeyboard
import io.github.cuongnq93.vyu.protocol.input.ModState
import io.github.cuongnq93.vyu.protocol.input.Scheduler
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.CAPS_LOCK
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.COMMAND
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.SHIFT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The deck's keys (design/android/components/Keyboard.md, ModifierKey.md, Key.md) on a fake clock. */
class DeckKeysTest {
    private class Clock {
        var now = 0L
        private class Task(val at: Long, val action: () -> Unit, var cancelled: Boolean = false)
        private val tasks = ArrayList<Task>()
        val scheduler = Scheduler { delay, action ->
            val t = Task(now + delay, action)
            tasks.add(t)
            ({ t.cancelled = true })
        }
        fun advanceTo(t: Long) {
            while (true) {
                val next = tasks.filter { !it.cancelled && it.at <= t }.minByOrNull { it.at } ?: break
                tasks.remove(next)
                now = next.at
                next.action()
            }
            now = t
        }
    }

    private val clock = Clock()
    private val sent = ArrayList<InputEvent>()
    private val felt = ArrayList<DeckFeedback>()
    private val keys = DeckKeys(clock.scheduler, { clock.now }, { felt.add(it) }).apply { target = DeckTarget.Mac { sent.addAll(it) } }

    private fun k(id: String) = MacKeyboard.key(id)
    private fun tap(id: String) {
        keys.down(k(id))
        keys.up(k(id))
    }
    private fun pressed() = sent.filterIsInstance<InputEvent.Key>().filter { it.down }.map { it.hidUsage to it.modifiers }

    @Test fun aLetterIsOnePress() {
        tap("h")
        assertEquals(listOf(InputEvent.Key(0x0B, true, 0L), InputEvent.Key(0x0B, false, 0L)), sent)
        assertEquals(listOf(DeckFeedback.KEY), felt)
    }

    @Test fun aTappedCommandMakesTheNextKeyAShortcutThenLetsGo() {
        clock.now = 1_000
        tap("lcommand")
        assertEquals(ModState.LATCHED, keys.latch.state(COMMAND))
        clock.now = 2_000
        tap("s")
        // ⌘'s own key around S, as a keyboard sends it.
        assertEquals(listOf(0xE3 to COMMAND, 0x16 to COMMAND), pressed())
        assertEquals(ModState.OFF, keys.latch.state(COMMAND))
        assertEquals(listOf(DeckFeedback.KEY, DeckFeedback.LATCH, DeckFeedback.KEY, DeckFeedback.UNLATCH), felt)
    }

    @Test fun aDoubleTappedCommandStays() {
        clock.now = 1_000
        tap("lcommand")
        clock.now = 1_200
        tap("lcommand")
        assertEquals(ModState.LOCKED, keys.latch.state(COMMAND))
        tap("c")
        tap("v")
        assertEquals(listOf(0xE3 to COMMAND, 0x06 to COMMAND, 0xE3 to COMMAND, 0x19 to COMMAND), pressed())
        assertEquals(ModState.LOCKED, keys.latch.state(COMMAND))
    }

    @Test fun aHeldCommandWithAnotherFingerIsAChordAndNoLatch() {
        keys.down(k("rcommand"))
        tap("z")
        keys.up(k("rcommand"))
        assertEquals(listOf(0xE3 to COMMAND, 0x1D to COMMAND), pressed())
        assertEquals(ModState.OFF, keys.latch.state(COMMAND))
        assertFalse(felt.contains(DeckFeedback.LATCH))
    }

    @Test fun clicksCarryWhatIsHeldAndLatched() {
        clock.now = 1_000
        tap("lshift")
        keys.down(k("lcommand"))
        assertEquals(SHIFT or COMMAND, keys.modifiers)
    }

    @Test fun deleteRepeatsWhileHeld() {
        keys.down(k("delete"))
        assertEquals(1, pressed().size)
        clock.advanceTo(499)
        assertEquals(1, pressed().size)
        clock.advanceTo(500)
        assertEquals(2, pressed().size)
        clock.advanceTo(600)
        assertEquals(4, pressed().size)
        keys.up(k("delete"))
        clock.advanceTo(2_000)
        assertEquals(4, pressed().size)
        assertTrue(pressed().all { it.first == 0x2A })
    }

    @Test fun lettersDoNotRepeat() {
        keys.down(k("a"))
        clock.advanceTo(2_000)
        assertEquals(1, pressed().size)
    }

    @Test fun capsLockSendsItsKeyAndLightsItsLed() {
        tap("capslock")
        assertTrue(keys.capsOn)
        assertEquals(listOf(0x39 to 0L), pressed())
        tap("capslock")
        assertFalse(keys.capsOn)
    }

    @Test fun capsLockAddsItsFlagToEveryKeyWhileOn() {
        tap("h")
        assertEquals(listOf(0x0B to 0L), pressed())
        sent.clear()
        tap("capslock")
        assertEquals(listOf(0x39 to 0L), pressed())
        sent.clear()
        tap("h")
        assertEquals(listOf(0x0B to CAPS_LOCK), pressed())
        sent.clear()
        keys.down(k("delete"))
        clock.advanceTo(2_000)
        keys.up(k("delete"))
        assertTrue(pressed().size > 2)
        assertTrue(pressed().all { it.second == CAPS_LOCK })
        sent.clear()
        keys.down(k("lshift"))
        keys.down(k("h"))
        val mods = sent.filterIsInstance<InputEvent.Key>()
        assertEquals(listOf(0xE1, 0x0B), mods.filter { it.down }.map { it.hidUsage })
        assertEquals(SHIFT, mods[0].modifiers)
        assertEquals(SHIFT or CAPS_LOCK, mods[1].modifiers)
        keys.up(k("h"))
        keys.up(k("lshift"))
        sent.clear()
        tap("capslock")
        sent.clear()
        tap("h")
        assertEquals(listOf(0x0B to 0L), pressed())
    }

    @Test fun fnIsNeverSent() {
        var held = false
        var tapped = 0
        keys.onFn = { held = it }
        keys.onFnTap = { tapped++ }
        keys.down(k("fn"))
        assertTrue(held)
        clock.now = 100
        keys.up(k("fn"))
        assertFalse(held)
        assertEquals(1, tapped)
        assertTrue(sent.isEmpty())
    }

    @Test fun fnHeldForAFunctionKeyIsNoTap() {
        var tapped = 0
        keys.onFnTap = { tapped++ }
        keys.down(k("fn"))
        keys.functionKey(5)
        keys.up(k("fn"))
        assertEquals(0, tapped)
        assertEquals(listOf(0x3E to 0L), pressed())
    }

    @Test fun fnHeldLongIsNoTap() {
        var tapped = 0
        keys.onFnTap = { tapped++ }
        keys.down(k("fn"))
        clock.now = 400
        keys.up(k("fn"))
        assertEquals(0, tapped)
    }

    @Test fun escapeFromTheBar() {
        keys.escape()
        assertEquals(listOf(0x29 to 0L), pressed())
    }

    @Test fun releaseAllStopsRepeats() {
        keys.down(k("left"))
        keys.releaseAll()
        clock.advanceTo(2_000)
        assertEquals(1, pressed().size)
    }

    @Test fun intoAnAppField() {
        val typed = StringBuilder()
        var deletes = 0
        var submits = 0
        var escapes = 0
        keys.target = object : DeckTarget.Field {
            override fun type(c: Char) { typed.append(c) }
            override fun delete() { deletes++ }
            override fun submit() { submits++ }
            override fun escape() { escapes++ }
        }
        tap("t")
        clock.now = 1_000
        tap("lshift")
        tap("e")
        tap("1")
        tap("capslock")
        tap("s")
        clock.now = 5_000
        tap("rshift")
        tap("t")
        tap("delete")
        tap("return")
        keys.escape()
        assertEquals("tE1St", typed.toString())
        assertEquals(1, deletes)
        assertEquals(1, submits)
        assertEquals(1, escapes)
        assertTrue(sent.isEmpty())
    }

    @Test fun aHeldReturnThatClosesTheFieldNeverRepeatsIntoTheMac() {
        val mac = DeckTarget.Mac { sent.addAll(it) }
        keys.target = object : DeckTarget.Field {
            override fun type(c: Char) = Unit
            override fun delete() = Unit
            override fun submit() { keys.target = mac }
            override fun escape() = Unit
        }
        keys.down(k("return"))
        clock.advanceTo(5_000)
        keys.up(k("return"))
        assertTrue(sent.isEmpty())
    }

    @Test fun aShortcutIntoAnAppFieldTypesNothing() {
        val typed = StringBuilder()
        keys.target = object : DeckTarget.Field {
            override fun type(c: Char) { typed.append(c) }
            override fun delete() = Unit
            override fun submit() = Unit
            override fun escape() = Unit
        }
        keys.down(k("lcommand"))
        tap("a")
        assertEquals("", typed.toString())
    }

    @Test
    fun aModifierHeldThroughAClickIsAChordAndLatchesNothing() {
        keys.down(k("lcommand"))
        assertEquals(COMMAND, keys.chordModifiers())
        felt.clear()
        keys.up(k("lcommand"))
        assertEquals(ModState.OFF, keys.latch.state(COMMAND))
        assertFalse(felt.contains(DeckFeedback.LATCH))
    }

    @Test
    fun aClickStillTakesTheLatchedModifiers() {
        tap("lcommand")
        assertEquals(COMMAND, keys.chordModifiers())
        assertEquals(COMMAND, keys.latch.active)
    }

    @Test
    fun aModifierTappedWithNoClickStillLatches() {
        tap("lcommand")
        assertEquals(ModState.LATCHED, keys.latch.state(COMMAND))
    }
}
