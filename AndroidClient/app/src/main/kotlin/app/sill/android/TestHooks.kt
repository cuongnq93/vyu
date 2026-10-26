package app.sill.android

import android.content.Intent

/**
 * TEST ONLY launch extras, honoured only by Sill check (a -Psill.testHooks=true build). Every other
 * build ignores them: any app can start this activity with extras.
 *   --es sillConnect HOST:PORT       connect by address at launch
 *   --es sillCode CODE               type this code the first time the pairing card asks for one
 *   --es sillServiceType _x._tcp     browse this service type instead of _sill._tcp (a test host's)
 *   --ez sillDialLoopback true       dial each row at 127.0.0.1 and its port (adb reverse to the Mac)
 *   --es sillTapRow PREFIX           tap the first row whose name starts with PREFIX, once
 *   --ez sillHoldCommands true       log a window picked, a window's light and an app launched instead of sending them
 *   --es sillOpen settings           1.5 s after the session's window list, open what it names on the stream screen
 *   --es sillLayout NAME             draw this stream arrangement whatever the size: landscape, phone, halves,
 *                                    or tabletop (a stand-in hinge 24 dp tall across the middle)
 *   --es sillOrient portrait|landscape   hold the activity in this orientation (the arrangements' photographs)
 *   --ei sillDecoderMaxWidth N       no decoder starts a picture wider than N px (the decoder's notice, with the test pattern)
 */
data class TestHooks(
    val connect: String? = null,
    val code: String? = null,
    val serviceType: String? = null,
    val dialLoopback: Boolean = false,
    val tapRow: String? = null,
    /** The test host acts on this Mac's real windows and apps; these are logged instead (Global Constraints). */
    val holdCommands: Boolean = false,
    val open: String? = null,
    val decoderMaxWidth: Int? = null,
    val layout: String? = null,
    val orient: String? = null,
) {
    companion object {
        fun from(intent: Intent?): TestHooks {
            if (!BuildConfig.TEST_HOOKS || intent == null) return TestHooks()
            return TestHooks(
                connect = intent.getStringExtra("sillConnect"),
                code = intent.getStringExtra("sillCode"),
                serviceType = intent.getStringExtra("sillServiceType"),
                dialLoopback = intent.getBooleanExtra("sillDialLoopback", false),
                tapRow = intent.getStringExtra("sillTapRow"),
                holdCommands = intent.getBooleanExtra("sillHoldCommands", false),
                open = intent.getStringExtra("sillOpen"),
                layout = intent.getStringExtra("sillLayout"),
                orient = intent.getStringExtra("sillOrient"),
                decoderMaxWidth = if (intent.hasExtra("sillDecoderMaxWidth")) intent.getIntExtra("sillDecoderMaxWidth", 0) else null,
            )
        }
    }
}
