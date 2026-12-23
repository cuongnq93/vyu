package io.github.cuongnq93.vyu.android

import android.app.Application
import io.github.cuongnq93.vyu.android.discovery.NsdBrowser
import io.github.cuongnq93.vyu.android.identity.DeviceIdentity
import io.github.cuongnq93.vyu.android.session.DeviceInfo
import io.github.cuongnq93.vyu.android.session.DevicePrefs
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.video.HevcDecoder
import io.github.cuongnq93.vyu.protocol.saved.SavedMacsFile
import io.github.cuongnq93.vyu.protocol.tls.DeviceCredentials

/** Every log line's tag. Never a pairing code, a proof, a recognition key or a key in a line. */
const val TAG = "Vyu"

class VyuApplication : Application() {
    /** Everything that outlives an activity, made at its first use (on the main thread). */
    val graph: AppGraph by lazy { AppGraph(this) }
}

class AppGraph(app: Application) {
    val store = SavedMacsFile(app.filesDir)
    val device = DeviceInfo(app)

    /** This device's own settings and memory (the Vyu bar's thumbnail order, per Mac). */
    val prefs = DevicePrefs(app)

    /** Made at the first launch (the keystore can take a second); a new key forgets every saved Mac. */
    val credentials: DeviceCredentials = DeviceIdentity.load(store)

    val browser = NsdBrowser(app)

    val decoder = HevcDecoder()

    val client = StreamClient(app, credentials, store, device, decoder, browser)
}
