package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.KeyModifiers

/** The vector symbol a key shows (design/icons/glyphs/key_*.svg); the app maps each to its drawable. */
enum class KeyGlyph { COMMAND, OPTION, CONTROL, SHIFT, CAPS_LOCK, DELETE, RETURN, TAB, ESCAPE, GLOBE, ARROW_LEFT, ARROW_UP, ARROW_DOWN, ARROW_RIGHT }

/** How a key is drawn and what it does (design/android/components/Key.md, ModifierKey.md). */
enum class KeyKind {
    /** A letter, upper case, centred (key-letter). */
    LETTER,
    /** Two characters, the shifted one above in the muted label colour (key-legend). */
    LEGEND,
    /** A symbol at the outer top corner and a word at the bottom (tab, delete, return). */
    SPECIAL,
    /** ⇧ ⌃ ⌥ ⌘: off, latched or locked (ModifierLatch). */
    MODIFIER,
    /** SPECIAL with the caps lock LED. */
    CAPS_LOCK,
    /** fn and the globe: never sent; held, the Vyu bar shows F1–F12; tapped, the system keyboard comes up. */
    FN,
    /** No label. */
    SPACE,
    /** Its symbol alone. */
    ARROW,
}

/**
 * One key of the deck's Mac keyboard. [usage]: the USB HID usage sent (null for fn); the Mac's input
 * method makes the character, so the labels are always the US layout's. [label]: LETTER's capital,
 * LEGEND's unshifted character, the word of a SPECIAL, MODIFIER or CAPS_LOCK key ("command"), "fn".
 * [right]: a key on the board's right, whose symbol and word swap corners. [spoken]: TalkBack's name
 * for it, in English like the label (the app adds the state in the person's language).
 */
data class MacKey(
    val id: String,
    val usage: Int?,
    val kind: KeyKind,
    val label: String = "",
    val upper: String? = null,
    val glyph: KeyGlyph? = null,
    val right: Boolean = false,
    val modifier: Long = 0L,
    val repeats: Boolean = false,
    val spoken: String,
)

/** One place in a row, [widthU] units wide; two keys share one place stacked (▲ over ▼). */
data class KeySlot(val widthU: Float, val keys: List<MacKey>) {
    init {
        require(keys.size in 1..2) { "a slot holds one key, or two stacked" }
    }
}

/**
 * The US (ANSI) Mac keyboard of the deck, its function row replaced by the Vyu bar
 * (design/android/layout.md, "Bàn phím (US, ANSI)"): five rows of exactly [ROW_UNITS] units.
 */
object MacKeyboard {
    const val ROW_UNITS = 14.5f

    private const val DIGITS = "1234567890"
    private const val SHIFTED_DIGITS = "!@#$%^&*()"

    /** Where a book splits the board at its fold (BookLayout): after 6, T, G and B, the space bar halved. */
    private val SPLIT_AFTER = listOf("6", "t", "g", "b")

    private fun letter(c: Char) =
        MacKey(c.toString(), 0x04 + (c - 'a'), KeyKind.LETTER, label = c.uppercaseChar().toString(), spoken = c.uppercaseChar().toString())

    private fun legend(id: String, usage: Int, lower: String, upper: String, spoken: String) =
        MacKey(id, usage, KeyKind.LEGEND, label = lower, upper = upper, spoken = spoken)

    private fun modifier(id: String, usage: Int, word: String, glyph: KeyGlyph, flag: Long, right: Boolean, spoken: String) =
        MacKey(id, usage, KeyKind.MODIFIER, label = word, glyph = glyph, right = right, modifier = flag, spoken = spoken)

    private fun arrow(id: String, usage: Int, glyph: KeyGlyph, spoken: String) =
        MacKey(id, usage, KeyKind.ARROW, glyph = glyph, repeats = true, spoken = spoken)

    private fun one(key: MacKey, widthU: Float = 1f) = KeySlot(widthU, listOf(key))

    val rows: List<List<KeySlot>> = listOf(
        listOf(one(legend("grave", 0x35, "`", "~", "Grave accent"))) +
            DIGITS.mapIndexed { i, d -> one(legend(d.toString(), 0x1E + i, d.toString(), SHIFTED_DIGITS[i].toString(), d.toString())) } +
            listOf(
                one(legend("minus", 0x2D, "-", "_", "Minus")),
                one(legend("equals", 0x2E, "=", "+", "Equals")),
                one(MacKey("delete", HidCharacters.BACKSPACE, KeyKind.SPECIAL, label = "delete", glyph = KeyGlyph.DELETE, right = true, repeats = true, spoken = "Delete"), 1.5f),
            ),
        listOf(one(MacKey("tab", HidCharacters.TAB, KeyKind.SPECIAL, label = "tab", glyph = KeyGlyph.TAB, spoken = "Tab"), 1.5f)) +
            "qwertyuiop".map { one(letter(it)) } +
            listOf(
                one(legend("lbracket", 0x2F, "[", "{", "Left bracket")),
                one(legend("rbracket", 0x30, "]", "}", "Right bracket")),
                one(legend("backslash", 0x31, "\\", "|", "Backslash")),
            ),
        listOf(one(MacKey("capslock", 0x39, KeyKind.CAPS_LOCK, label = "caps lock", glyph = KeyGlyph.CAPS_LOCK, spoken = "Caps lock"), 1.75f)) +
            "asdfghjkl".map { one(letter(it)) } +
            listOf(
                one(legend("semicolon", 0x33, ";", ":", "Semicolon")),
                one(legend("quote", 0x34, "'", "\"", "Quote")),
                one(MacKey("return", HidCharacters.RETURN, KeyKind.SPECIAL, label = "return", glyph = KeyGlyph.RETURN, right = true, repeats = true, spoken = "Return"), 1.75f),
            ),
        listOf(one(modifier("lshift", 0xE1, "shift", KeyGlyph.SHIFT, KeyModifiers.SHIFT, right = false, spoken = "Shift"), 2.25f)) +
            "zxcvbnm".map { one(letter(it)) } +
            listOf(
                one(legend("comma", 0x36, ",", "<", "Comma")),
                one(legend("period", 0x37, ".", ">", "Period")),
                one(legend("slash", 0x38, "/", "?", "Slash")),
                one(modifier("rshift", 0xE5, "shift", KeyGlyph.SHIFT, KeyModifiers.SHIFT, right = true, spoken = "Shift"), 2.25f),
            ),
        listOf(
            one(MacKey("fn", null, KeyKind.FN, label = "fn", glyph = KeyGlyph.GLOBE, spoken = "Function, globe")),
            one(modifier("lcontrol", 0xE0, "control", KeyGlyph.CONTROL, KeyModifiers.CONTROL, right = false, spoken = "Control")),
            one(modifier("loption", 0xE2, "option", KeyGlyph.OPTION, KeyModifiers.OPTION, right = false, spoken = "Option")),
            one(modifier("lcommand", 0xE3, "command", KeyGlyph.COMMAND, KeyModifiers.COMMAND, right = false, spoken = "Command"), 1.25f),
            one(MacKey("space", 0x2C, KeyKind.SPACE, repeats = true, spoken = "Space"), 5f),
            one(modifier("rcommand", 0xE7, "command", KeyGlyph.COMMAND, KeyModifiers.COMMAND, right = true, spoken = "Command"), 1.25f),
            one(modifier("roption", 0xE6, "option", KeyGlyph.OPTION, KeyModifiers.OPTION, right = true, spoken = "Option")),
            one(arrow("left", HidCharacters.LEFT_ARROW, KeyGlyph.ARROW_LEFT, "Left arrow")),
            KeySlot(1f, listOf(arrow("up", HidCharacters.UP_ARROW, KeyGlyph.ARROW_UP, "Up arrow"), arrow("down", HidCharacters.DOWN_ARROW, KeyGlyph.ARROW_DOWN, "Down arrow"))),
            one(arrow("right", HidCharacters.RIGHT_ARROW, KeyGlyph.ARROW_RIGHT, "Right arrow")),
        ),
    )

    /** Every key once, row by row. */
    val keys: List<MacKey> = rows.flatten().flatMap { it.keys }

    fun key(id: String): MacKey = keys.first { it.id == id }

    /**
     * The board split at a book's fold, as split keyboards cut it: each row's left and right halves,
     * after 6, T, G and B, and the space bar halved into two 2.5u places of the same key.
     */
    val splitRows: List<Pair<List<KeySlot>, List<KeySlot>>> = rows.mapIndexed { r, row ->
        if (r < SPLIT_AFTER.size) {
            val cut = row.indexOfFirst { slot -> slot.keys.first().id == SPLIT_AFTER[r] } + 1
            row.subList(0, cut) to row.subList(cut, row.size)
        } else {
            val space = row.indexOfFirst { slot -> slot.keys.first().id == "space" }
            val half = KeySlot(2.5f, row[space].keys)
            (row.subList(0, space) + half) to (listOf(half) + row.subList(space + 1, row.size))
        }
    }
}
