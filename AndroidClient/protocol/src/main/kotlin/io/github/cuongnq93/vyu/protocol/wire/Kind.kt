package io.github.cuongnq93.vyu.protocol.wire

/** Message kinds, as Sources/StreamProtocol/StreamMessage.swift numbers them. 29–31 stay free. */
enum class Kind(val raw: Int) {
    PARAMETER_SETS(0),
    FRAME(1),
    WINDOW_LIST(2),
    THUMBNAIL(3),
    APP_ICON(4),
    APP_LIST(5),
    SELECT_SOURCE(6),
    LAUNCH_APP(7),
    INPUT(8),
    VIEWPORT(9),
    PING(10),
    PONG(11),
    CLIENT_STATS(12),
    TICK(13),
    CURSOR_SHAPE(14),
    WINDOW_COMMAND(15),
    HOST_SETTINGS(16),
    CHANGE_SETTINGS(17),
    MAC_INFO(18),
    PAIR_REQUEST(19),
    PAIR_RESULT(20),
    PAIRING_WANTED(21),
    GOODBYE(22),
    HELLO(23),
    MAC_MENU(24),
    PRESS_MENU_ITEM(25),
    MAC_POINTER(26),
    FETCH_MENU(27),
    GESTURE(28),
    CLIPBOARD(32),

    /** Never sent: what a header of a kind this build does not know reads as. Its payload is skipped. */
    UNKNOWN(255);

    companion object {
        private val byRaw = entries.associateBy { it.raw }
        fun of(raw: Int): Kind = byRaw[raw] ?: UNKNOWN
    }
}
