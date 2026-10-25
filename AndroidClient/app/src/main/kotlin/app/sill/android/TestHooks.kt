package app.sill.android

import android.content.Intent

/**
 * TEST ONLY launch extras, honoured only by Sill check (a -Psill.testHooks=true build). Every other
 * build ignores them: any app can start this activity with extras.
 *   --es sillConnect HOST:PORT   connect by address at launch
 *   --es sillCode CODE           type this code the first time the pairing card asks for one
 */
data class TestHooks(val connect: String? = null, val code: String? = null) {
    companion object {
        fun from(intent: Intent?): TestHooks {
            if (!BuildConfig.TEST_HOOKS || intent == null) return TestHooks()
            return TestHooks(intent.getStringExtra("sillConnect"), intent.getStringExtra("sillCode"))
        }
    }
}
