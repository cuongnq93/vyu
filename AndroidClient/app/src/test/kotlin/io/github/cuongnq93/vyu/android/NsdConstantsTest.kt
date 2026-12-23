package io.github.cuongnq93.vyu.android

import android.net.nsd.NsdManager
import io.github.cuongnq93.vyu.protocol.policy.ResolveQueue
import org.junit.Assert.assertEquals
import org.junit.Test

/** ResolveQueue writes NsdManager's error code out by number; here it meets Android's own constant (compile-time, so no device is needed). */
class NsdConstantsTest {
    @Test fun alreadyActiveIsAndroids() = assertEquals(NsdManager.FAILURE_ALREADY_ACTIVE, ResolveQueue.ALREADY_ACTIVE)
}
