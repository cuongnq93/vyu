package app.sill.android.identity

import android.util.Log
import app.sill.android.TAG
import app.sill.protocol.saved.SavedMacsFile
import app.sill.protocol.tls.DeviceCredentials

/** This device's key, and what follows when it is new: no saved Mac knows it, so the list goes (spec §5). */
object DeviceIdentity {
    fun load(store: SavedMacsFile): DeviceCredentials {
        val loaded = KeystoreCredentials.load()
        if (loaded.created) {
            store.delete()
            Log.i(TAG, "identity: a new device key; saved Macs forgotten")
        }
        return loaded.credentials
    }
}
