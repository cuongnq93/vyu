package app.sill.android

import android.app.Application
import app.sill.android.discovery.NsdBrowser
import app.sill.android.identity.DeviceIdentity
import app.sill.android.session.DeviceInfo
import app.sill.android.session.DevicePrefs
import app.sill.android.session.StreamClient
import app.sill.android.video.HevcDecoder
import app.sill.protocol.saved.SavedMacsFile
import app.sill.protocol.tls.DeviceCredentials

/** Every log line's tag. Never a pairing code, a proof, a recognition key or a key in a line. */
const val TAG = "Sill"

class SillApplication : Application() {
    /** Everything that outlives an activity, made at its first use (on the main thread). */
    val graph: AppGraph by lazy { AppGraph(this) }
}

class AppGraph(app: Application) {
    val store = SavedMacsFile(app.filesDir)
    val device = DeviceInfo(app)

    /** This device's own settings and memory (the Sill bar's thumbnail order, per Mac). */
    val prefs = DevicePrefs(app)

    /** Made at the first launch (the keystore can take a second); a new key forgets every saved Mac. */
    val credentials: DeviceCredentials = DeviceIdentity.load(store)

    val browser = NsdBrowser(app)

    val decoder = HevcDecoder()

    val client = StreamClient(app, credentials, store, device, decoder, browser)
}
