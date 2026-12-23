package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.Goodbye
import io.github.cuongnq93.vyu.protocol.policy.GoodbyePolicy
import io.github.cuongnq93.vyu.protocol.policy.GoodbyePolicy.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoodbyePolicyTest {
    private fun outcome(reason: String, saved: Boolean = true, message: String? = null, reconnect: Boolean? = null, minimum: String? = null) =
        GoodbyePolicy.outcome(Goodbye(reason, message, minimum, reconnect), saved)

    @Test fun noGoodbyeReconnects() {
        val o = GoodbyePolicy.outcome(null, saved = true)
        assertEquals(Words.DISCONNECTED, o.words)
        assertTrue(o.reconnect)
        assertTrue(o.remoteAllowed)
        assertFalse(o.isNotice)
        assertFalse(GoodbyePolicy.outcome(null, saved = false).remoteAllowed)
    }

    @Test fun quitReconnectsAfterTheRowHasGone() {
        val o = outcome(Goodbye.QUIT)
        assertEquals(Words.QUIT, o.words)
        assertTrue(o.reconnect)
        assertEquals(3_000L, o.firstDialDelayMs)
    }

    @Test fun removedEndsAndRevokesASavedMac() {
        val o = outcome(Goodbye.REMOVED)
        assertEquals(Words.REMOVED, o.words)
        assertFalse(o.reconnect)
        assertTrue(o.revoke)
        assertFalse(outcome(Goodbye.REMOVED, saved = false).revoke)
    }

    @Test fun pairingRequiredEnds() {
        val o = outcome(Goodbye.PAIRING_REQUIRED)
        assertEquals(Words.PAIRING_REQUIRED, o.words)
        assertFalse(o.reconnect)
    }

    @Test fun remoteOffAndInternetOffReconnectOnlyAtHome() {
        for ((reason, words) in listOf(Goodbye.REMOTE_OFF to Words.REMOTE_OFF, Goodbye.INTERNET_OFF to Words.INTERNET_OFF)) {
            val o = outcome(reason)
            assertEquals(words, o.words)
            assertTrue(o.reconnect)
            assertFalse(o.remoteAllowed)
        }
    }

    @Test fun busyReconnects() {
        val o = outcome(Goodbye.BUSY)
        assertEquals(Words.BUSY, o.words)
        assertTrue(o.reconnect)
    }

    @Test fun updateShowsTheMacsOwnWordsAndReconnectsOnlyWhenAsked() {
        val o = outcome(Goodbye.UPDATE, message = "Update Vyu on your device.\nIt needs 1.2.", minimum = "1.2")
        assertEquals(Words.UPDATE, o.words)
        assertEquals("Update Vyu on your device. It needs 1.2.", o.message)
        assertEquals("1.2", o.minimumVersion)
        assertTrue(o.isNotice)
        assertFalse(o.reconnect)
        assertTrue(outcome(Goodbye.UPDATE, reconnect = true).reconnect)
    }

    @Test fun anUnknownReasonIsANotice() {
        val o = outcome("later", message = "x".repeat(400), reconnect = true)
        assertEquals(Words.CLOSED, o.words)
        assertEquals(300, o.message!!.length)
        assertTrue(o.isNotice)
        assertTrue(o.reconnect)
        val quiet = outcome("", message = "\u0007")
        assertNull(quiet.message)
        assertFalse(quiet.reconnect)
    }

    @Test fun aMinimumVersionThatIsNotAVersionIsDropped() =
        assertNull(outcome(Goodbye.UPDATE, minimum = "1.2; rm -rf").minimumVersion)
}
