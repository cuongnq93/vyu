package io.github.cuongnq93.vyu.android.identity

import android.util.Log
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.protocol.saved.SavedMacsFile
import io.github.cuongnq93.vyu.protocol.tls.DeviceCredentials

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
