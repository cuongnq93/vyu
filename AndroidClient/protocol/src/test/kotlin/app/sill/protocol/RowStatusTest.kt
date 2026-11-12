package app.sill.protocol

import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.policy.GoodbyePolicy
import app.sill.protocol.policy.RowLabel
import app.sill.protocol.policy.RowStatus
import app.sill.protocol.policy.RowStatuses
import app.sill.protocol.policy.StatusAction
import app.sill.protocol.saved.SavedMac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RowStatusTest {
    private val mac = SavedMac(
        macID = "M", fingerprint = Base64Url.encode(ByteArray(32) { 1 }), name = "Studio",
        recognitionKey = Base64Url.encode(ByteArray(32) { 3 }), pairedAt = 1.0,
    )

    @Test fun eachLabelHasItsChip() {
        assertEquals(RowStatus.PAIRED, RowStatuses.of(RowLabel.Paired(mac)))
        assertEquals(RowStatus.NOT_PAIRED, RowStatuses.of(RowLabel.NotPaired(null)))
        assertEquals(RowStatus.NOT_PAIRED, RowStatuses.of(RowLabel.NotPaired(mac)))
        assertEquals(RowStatus.OPEN, RowStatuses.of(RowLabel.Open))
        assertEquals(RowStatus.NEEDS_UPDATE, RowStatuses.of(RowLabel.NeedsUpdate))
    }

    @Test fun removedAndPairingRequiredOfferPair() {
        assertEquals(StatusAction.Pair("Studio"), RowStatuses.actionAfter(GoodbyePolicy.Words.REMOVED, "Studio"))
        assertEquals(StatusAction.Pair("remote:M"), RowStatuses.actionAfter(GoodbyePolicy.Words.PAIRING_REQUIRED, "remote:M"))
    }

    @Test fun otherEndingsOfferNothing() {
        for (w in GoodbyePolicy.Words.entries) {
            if (w == GoodbyePolicy.Words.REMOVED || w == GoodbyePolicy.Words.PAIRING_REQUIRED) continue
            assertNull(w.name, RowStatuses.actionAfter(w, "Studio"))
        }
    }

    @Test fun noRowNoButton() = assertNull(RowStatuses.actionAfter(GoodbyePolicy.Words.REMOVED, null))
}
