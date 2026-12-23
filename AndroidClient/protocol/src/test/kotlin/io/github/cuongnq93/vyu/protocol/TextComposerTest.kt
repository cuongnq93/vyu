package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.LatchedKeys
import io.github.cuongnq93.vyu.protocol.input.SoftKeyboardEdits
import io.github.cuongnq93.vyu.protocol.input.TextComposer
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextComposerTest {
    private val bs = InputEvent.Text(TextComposer.BACKSPACE)
    private fun t(s: String) = InputEvent.Text(s)

    @Test fun committedTextIsTyped() = assertEquals(listOf(t("hi")), TextComposer().commit("hi"))

    @Test fun aComposingRegionIsTypedAsItChanges() {
        val c = TextComposer()
        assertEquals(listOf(t("a")), c.setComposing("a"))
        assertEquals(listOf(t("a")), c.setComposing("aa"))
        assertEquals(listOf(bs, bs, t("â")), c.setComposing("â")) // Telex turns "aa" into "â"
        assertEquals(emptyList<InputEvent>(), c.commit("â"))
        assertEquals(listOf(t(" ")), c.commit(" "))
    }

    @Test fun aSuggestionReplacesTheWord() {
        val c = TextComposer()
        c.setComposing("teh")
        assertEquals(listOf(bs, bs, t("he")), c.commit("the"))
    }

    @Test fun deletingBeforeTheCursorShrinksTheRegion() {
        val c = TextComposer()
        c.setComposing("ab")
        assertEquals(listOf(bs), c.deleteBefore(1))
        assertEquals(listOf(t("c")), c.setComposing("ac"))
        assertEquals(listOf(bs, bs), TextComposer().deleteBefore(2))
    }

    @Test fun finishingKeepsWhatWasTyped() {
        val c = TextComposer()
        c.setComposing("ok")
        assertTrue(c.finish().isEmpty())
        assertEquals(listOf(t("!")), c.commit("!"))
    }

    @Test fun anEmojiIsOneCharacter() {
        val c = TextComposer()
        c.setComposing("😀")
        assertEquals(listOf(bs, t("😃")), c.setComposing("😃"))
    }

    @Test fun isComposingFollowsTheRegion() {
        val c = TextComposer()
        org.junit.Assert.assertFalse(c.isComposing)
        c.setComposing("c")
        org.junit.Assert.assertTrue(c.isComposing)
        c.commit("c")
        org.junit.Assert.assertFalse(c.isComposing)
        c.setComposing("a")
        c.finish()
        org.junit.Assert.assertFalse(c.isComposing)
    }

    // SoftKeyboardEdits: the InputConnection's calls, with the gate an open panel puts on the stream.

    private val none = emptyList<InputEvent>()

    /** Gboard's Telex composes every letter: "v", "vi", "vie" is typed on the Mac as it goes. */
    private fun telexVie(e: SoftKeyboardEdits) {
        assertEquals(listOf(t("v")), e.setComposing("v", 0L, true).events)
        assertEquals(listOf(t("i")), e.setComposing("vi", 0L, true).events)
        assertEquals(listOf(t("e")), e.setComposing("vie", 0L, true).events)
    }

    @Test fun aRegionKeptAcrossAPanelWouldDeleteTheMacsText() {
        // What the gate used to do: the finish dropped, the region kept, "a" after the panel is three backspaces.
        val c = TextComposer()
        c.setComposing("vie")
        assertEquals(listOf(bs, bs, bs, t("a")), c.setComposing("a"))
    }

    @Test fun aFinishWhileGatedClearsTheRegionAndTheNextLetterSendsNoBackspace() {
        val e = SoftKeyboardEdits()
        telexVie(e)
        // Settings opens: the input method's finish arrives after the gate closed, and is not dropped.
        assertEquals(SoftKeyboardEdits.Edit(), e.finish())
        assertFalse(e.isComposing)
        // Settings closes: "a" starts a new region.
        assertEquals(listOf(t("a")), e.setComposing("a", 0L, true).events)
    }

    @Test fun composingOrCommittingWhileGatedSendsNothingAndEndsTheRegion() {
        val composing = SoftKeyboardEdits()
        telexVie(composing)
        assertEquals(none, composing.setComposing("viet", 0L, false).events)
        assertFalse(composing.isComposing)
        assertEquals(listOf(t("a")), composing.setComposing("a", 0L, true).events)

        val committing = SoftKeyboardEdits()
        telexVie(committing)
        assertEquals(none, committing.commit("việt", 0L, false).events)
        assertFalse(committing.isComposing)
        assertEquals(listOf(t("a")), committing.commit("a", 0L, true).events)
    }

    @Test fun aDeleteWhileGatedSendsNothingAndEndsTheRegion() {
        val e = SoftKeyboardEdits()
        telexVie(e)
        assertEquals(SoftKeyboardEdits.Edit(), e.deleteBefore(1, KeyModifiers.COMMAND, false))
        assertFalse(e.isComposing)
        assertEquals(listOf(t("a")), e.setComposing("a", 0L, true).events)
    }

    @Test fun aGatedEditLeavesTheLatchAlone() {
        val e = SoftKeyboardEdits()
        assertEquals(SoftKeyboardEdits.Edit(), e.commit("c", KeyModifiers.COMMAND, false))
        assertEquals(SoftKeyboardEdits.Edit(), e.setComposing("c", KeyModifiers.COMMAND, false))
    }

    @Test fun aNewConnectionStartsWithNoRegion() {
        val e = SoftKeyboardEdits()
        telexVie(e)
        e.newConnection()
        assertFalse(e.isComposing)
        assertEquals(listOf(t("a")), e.setComposing("a", 0L, true).events)
    }

    @Test fun aShortcutLatchTakesTheFirstComposingLetter() {
        val e = SoftKeyboardEdits()
        val edit = e.setComposing("c", KeyModifiers.COMMAND, true)
        assertEquals(LatchedKeys.typed("c", KeyModifiers.COMMAND), edit.events)
        assertTrue(edit.latchSpent)
        assertTrue(edit.restartInput)
        assertFalse(e.isComposing)
    }

    @Test fun aLatchWaitsWhileARegionIsComposing() {
        val e = SoftKeyboardEdits()
        e.setComposing("ab", 0L, true)
        val edit = e.commit("ab", KeyModifiers.COMMAND, true)
        assertEquals(none, edit.events)
        assertFalse(edit.latchSpent)
        // Shift latched with nothing composing: typed text uses it up.
        assertTrue(e.commit("x", KeyModifiers.SHIFT, true).latchSpent)
    }
}
