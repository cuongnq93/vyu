package app.sill.android

import android.content.Intent

/**
 * TEST ONLY launch extras, honoured only by Sill check (a -Psill.testHooks=true build). Every other
 * build ignores them: any app can start this activity with extras.
 *   --es sillConnect HOST:PORT       connect by address at launch
 *   --es sillCode CODE               type this code the first time the pairing card asks for one
 *   --es sillPassword TEXT           type this password the first time the pairing card is at its Password step (with sillAddMac: submit it in the sheet)
 *   --es sillAddMac HOST:PORT        open the Add a Mac sheet with this address (with sillPassword: submit it at once, on the Password tab)
 *   --es sillPairingTab code|password   pick this tab once the pairing card is open
 *   --es sillServiceType _x._tcp     browse this service type instead of _sill._tcp (a test host's)
 *   --ez sillDialLoopback true       dial each row at 127.0.0.1 and its port (adb reverse to the Mac)
 *   --es sillTapRow PREFIX           tap the first row whose name starts with PREFIX, once
 *   --ez sillTapRemote true          tap the first Remote row (a saved Mac this network does not list) once it shows
 *   --ez sillHoldCommands true       log a window picked, a window's light and an app launched instead of sending them
 *   --es sillOpen settings           1.5 s after the session's window list, open what it names on the stream screen
 *   --es sillLayout NAME             draw this stream arrangement whatever the size: laptop (a stand-in hinge 24 dp
 *                                    tall across the middle), book (a stand-in fold down the middle), cover, coverland;
 *                                    plan 3's tabletop, halves, phone and landscape still work
 *   --es sillOrient portrait|landscape   hold the activity in this orientation (the arrangements' photographs)
 *   --ei sillTurnAfterMs N           N ms after the session's first window list, turn the activity (portrait ↔ landscape)
 *   --es sillLayoutAfter NAME        mid-session, draw this arrangement instead of sillLayout's (a fold or an unfold
 *   --ei sillLayoutAfterMs N           without a turn), N ms (4000 by default) after the session's first window list
 *   --es sillTheme light|dark        draw the light or the dark theme whatever the system's
 *   --ez sillGallery true            draw the TEST ONLY gallery instead of the connect screen
 *   --ez sillFnHeld true             show the Sill bar as with fn held (F1 to F12), for the photographs
 *   --ez sillSystemKeyboard true     1.5 s after the session's window list, bring up the system keyboard as the Keyboard key does
 *   --ei sillDecoderMaxWidth N       no decoder starts a picture wider than N px (the decoder's notice, with the test pattern)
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
                connect = intent.getStringExtra("sillConnect"),
                code = intent.getStringExtra("sillCode"),
                password = intent.getStringExtra("sillPassword"),
                addMac = intent.getStringExtra("sillAddMac"),
                pairingTab = intent.getStringExtra("sillPairingTab"),
                serviceType = intent.getStringExtra("sillServiceType"),
                dialLoopback = intent.getBooleanExtra("sillDialLoopback", false),
                tapRow = intent.getStringExtra("sillTapRow"),
                tapRemote = intent.getBooleanExtra("sillTapRemote", false),
                holdCommands = intent.getBooleanExtra("sillHoldCommands", false),
                open = intent.getStringExtra("sillOpen"),
                layout = intent.getStringExtra("sillLayout"),
                orient = intent.getStringExtra("sillOrient"),
                decoderMaxWidth = if (intent.hasExtra("sillDecoderMaxWidth")) intent.getIntExtra("sillDecoderMaxWidth", 0) else null,
                turnAfterMs = if (intent.hasExtra("sillTurnAfterMs")) intent.getIntExtra("sillTurnAfterMs", 0).toLong() else null,
                layoutAfter = intent.getStringExtra("sillLayoutAfter"),
                layoutAfterMs = intent.getIntExtra("sillLayoutAfterMs", 4_000).toLong(),
                theme = intent.getStringExtra("sillTheme"),
                gallery = intent.getBooleanExtra("sillGallery", false),
                fnHeld = intent.getBooleanExtra("sillFnHeld", false),
                systemKeyboard = intent.getBooleanExtra("sillSystemKeyboard", false),
            )
        }
    }
}
