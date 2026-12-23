package io.github.cuongnq93.vyu.android

import android.content.Intent

/**
 * TEST ONLY launch extras, honoured only by Vyu check (a -Pvyu.testHooks=true build). Every other
 * build ignores them: any app can start this activity with extras.
 *   --es vyuConnect HOST:PORT       connect by address at launch
 *   --es vyuCode CODE               type this code the first time the pairing card asks for one
 *   --es vyuPassword TEXT           type this password the first time the pairing card is at its Password step (with vyuAddMac: submit it in the sheet)
 *   --es vyuAddMac HOST:PORT        open the Add a Mac sheet with this address (with vyuPassword: submit it at once, on the Password tab)
 *   --es vyuPairingTab code|password   pick this tab once the pairing card is open
 *   --es vyuServiceType _x._tcp     browse this service type instead of _vyu._tcp (a test host's)
 *   --ez vyuDialLoopback true       dial each row at 127.0.0.1 and its port (adb reverse to the Mac)
 *   --es vyuTapRow PREFIX           tap the first row whose name starts with PREFIX, once
 *   --ez vyuTapRemote true          tap the first Remote row (a saved Mac this network does not list) once it shows
 *   --ez vyuHoldCommands true       log a window picked, a window's light and an app launched instead of sending them
 *   --es vyuOpen settings           1.5 s after the session's window list, open what it names on the stream screen
 *   --es vyuLayout NAME             draw this stream arrangement whatever the size: laptop (a stand-in hinge 24 dp
 *                                    tall across the middle), book (a stand-in fold down the middle), cover, coverland;
 *                                    plan 3's tabletop, halves, phone and landscape still work
 *   --es vyuOrient portrait|landscape   hold the activity in this orientation (the arrangements' photographs)
 *   --ei vyuTurnAfterMs N           N ms after the session's first window list, turn the activity (portrait ↔ landscape)
 *   --es vyuLayoutAfter NAME        mid-session, draw this arrangement instead of vyuLayout's (a fold or an unfold
 *   --ei vyuLayoutAfterMs N           without a turn), N ms (4000 by default) after the session's first window list
 *   --es vyuTheme light|dark        draw the light or the dark theme whatever the system's
 *   --ez vyuGallery true            draw the TEST ONLY gallery instead of the connect screen
 *   --ez vyuFnHeld true             show the Vyu bar as with fn held (F1 to F12), for the photographs
 *   --ez vyuSystemKeyboard true     1.5 s after the session's window list, bring up the system keyboard as the Keyboard key does
 *   --ei vyuDecoderMaxWidth N       no decoder starts a picture wider than N px (the decoder's notice, with the test pattern)
 */
data class TestHooks(
    val connect: String? = null,
    val code: String? = null,
    val password: String? = null,
    val addMac: String? = null,
    val pairingTab: String? = null,
    val serviceType: String? = null,
    val dialLoopback: Boolean = false,
    val tapRow: String? = null,
    val tapRemote: Boolean = false,
    /** The test host acts on this Mac's real windows and apps; these are logged instead (Global Constraints). */
    val holdCommands: Boolean = false,
    val open: String? = null,
    val decoderMaxWidth: Int? = null,
    val layout: String? = null,
    val orient: String? = null,
    /** A turn mid-session: the stream screen's picture must survive it (one SurfaceView for the session). */
    val turnAfterMs: Long? = null,
    /** A change of arrangement mid-session without a turn (a fold or an unfold), [layoutAfterMs] after the first window list. */
    val layoutAfter: String? = null,
    val layoutAfterMs: Long = 4_000L,
    val theme: String? = null,
    val gallery: Boolean = false,
    val fnHeld: Boolean = false,
    val systemKeyboard: Boolean = false,
) {
    companion object {
        fun from(intent: Intent?): TestHooks {
            if (!BuildConfig.TEST_HOOKS || intent == null) return TestHooks()
            return TestHooks(
                connect = intent.getStringExtra("vyuConnect"),
                code = intent.getStringExtra("vyuCode"),
                password = intent.getStringExtra("vyuPassword"),
                addMac = intent.getStringExtra("vyuAddMac"),
                pairingTab = intent.getStringExtra("vyuPairingTab"),
                serviceType = intent.getStringExtra("vyuServiceType"),
                dialLoopback = intent.getBooleanExtra("vyuDialLoopback", false),
                tapRow = intent.getStringExtra("vyuTapRow"),
                tapRemote = intent.getBooleanExtra("vyuTapRemote", false),
                holdCommands = intent.getBooleanExtra("vyuHoldCommands", false),
                open = intent.getStringExtra("vyuOpen"),
                layout = intent.getStringExtra("vyuLayout"),
                orient = intent.getStringExtra("vyuOrient"),
                decoderMaxWidth = if (intent.hasExtra("vyuDecoderMaxWidth")) intent.getIntExtra("vyuDecoderMaxWidth", 0) else null,
                turnAfterMs = if (intent.hasExtra("vyuTurnAfterMs")) intent.getIntExtra("vyuTurnAfterMs", 0).toLong() else null,
                layoutAfter = intent.getStringExtra("vyuLayoutAfter"),
                layoutAfterMs = intent.getIntExtra("vyuLayoutAfterMs", 4_000).toLong(),
                theme = intent.getStringExtra("vyuTheme"),
                gallery = intent.getBooleanExtra("vyuGallery", false),
                fnHeld = intent.getBooleanExtra("vyuFnHeld", false),
                systemKeyboard = intent.getBooleanExtra("vyuSystemKeyboard", false),
            )
        }
    }
}
