package app.sill.android

import android.net.nsd.NsdManager
import app.sill.protocol.policy.ResolveQueue
import org.junit.Assert.assertEquals
import org.junit.Test

/** ResolveQueue writes NsdManager's error code out by number; here it meets Android's own constant (compile-time, so no device is needed). */
class NsdConstantsTest {
    @Test fun alreadyActiveIsAndroids() = assertEquals(NsdManager.FAILURE_ALREADY_ACTIVE, ResolveQueue.ALREADY_ACTIVE)
}
