package app.sill.protocol

import app.sill.protocol.input.TextComposer
import app.sill.protocol.model.InputEvent
import org.junit.Assert.assertEquals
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
}
