package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.InputEvent

/**
 * The soft keyboard's text as the Mac receives it. An input method edits a composing region in place
 * (a word with suggestions; Vietnamese Telex turning "aa" into "â"), while the Mac takes only typed
 * text and backspaces: the region is typed as it goes, and each change sends the backspaces and the
 * text that turn what was typed into the new region. Counted in code points.
 */
class TextComposer {
    private var composing = ""

    /** Whether a region is typed on the Mac and not yet final. */
    val isComposing: Boolean get() = composing.isNotEmpty()

    fun setComposing(text: String): List<InputEvent> = replace(text).also { composing = text }

    fun commit(text: String): List<InputEvent> = replace(text).also { composing = "" }

    /** The region is final as it stands: it is already typed. */
    fun finish(): List<InputEvent> {
        composing = ""
        return emptyList()
    }

    /** The input method deleted [count] characters before the cursor. */
    fun deleteBefore(count: Int): List<InputEvent> {
        if (count <= 0) return emptyList()
        var end = composing.length
        repeat(minOf(count, composing.codePointCount(0, composing.length))) { end = composing.offsetByCodePoints(end, -1) }
        composing = composing.substring(0, end)
        return backspaces(count)
    }

    private fun replace(text: String): List<InputEvent> {
        val old = composing.codePoints().toArray()
        val new = text.codePoints().toArray()
        var common = 0
        while (common < old.size && common < new.size && old[common] == new[common]) common++
        val out = ArrayList<InputEvent>(backspaces(old.size - common))
        if (common < new.size) out.add(InputEvent.Text(String(new, common, new.size - common)))
        return out
    }

    private fun backspaces(n: Int): List<InputEvent> = List(n) { InputEvent.Text(BACKSPACE) }

    companion object {
        /** Typed as the backspace key (Input.swift). */
        const val BACKSPACE = "\u0008"
    }
}
