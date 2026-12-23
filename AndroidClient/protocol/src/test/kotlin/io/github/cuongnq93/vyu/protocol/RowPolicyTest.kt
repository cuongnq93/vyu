package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.policy.FoundRow
import io.github.cuongnq93.vyu.protocol.policy.RowLabel
import io.github.cuongnq93.vyu.protocol.policy.RowPolicy
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import org.junit.Assert.assertEquals
import org.junit.Test

class RowPolicyTest {
    private val key = ByteArray(32) { 3 }
    private val tag = RecognitionTag.make(key, ByteArray(6) { 5 })
    private val saved = SavedMac(
        macID = "M", fingerprint = Base64Url.encode(ByteArray(32) { 1 }), name = "Studio",
        recognitionKey = Base64Url.encode(key), pairedAt = 1.0,
    )

    private fun row(vararg txt: Pair<String, String?>) = FoundRow("Studio", mapOf(*txt))

    @Test fun aRowWithoutTheDoorKeyNeedsVyuUpdated() =
        assertEquals(RowLabel.NeedsUpdate, RowPolicy.label(row("r" to tag), SavedMacs(listOf(saved))))

    @Test fun aSavedMacsTagIsPaired() =
        assertEquals(RowLabel.Paired(saved), RowPolicy.label(row("p" to "1", "r" to tag), SavedMacs(listOf(saved))))

    @Test fun aMacThatRemovedThisDeviceIsNotPairedAndKeepsItsKey() {
        val revoked = saved.copy(revoked = true)
        assertEquals(RowLabel.NotPaired(revoked), RowPolicy.label(row("p" to "1", "r" to tag), SavedMacs(listOf(revoked))))
    }

    @Test fun anotherMacsTagIsNotPaired() {
        val other = RecognitionTag.make(ByteArray(32) { 9 }, ByteArray(6))
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(row("p" to "1", "r" to other), SavedMacs(listOf(saved))))
    }

    @Test fun noTagIsNotPaired() = assertEquals(RowLabel.NotPaired(null), RowPolicy.label(row("p" to "1"), SavedMacs()))

    @Test fun aDoorKeyWithoutAValueRequiresPairing() =
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(row("p" to null), SavedMacs()))

    @Test fun anOpenDoorIsOpenUnlessTheMacIsSaved() {
        assertEquals(RowLabel.Open, RowPolicy.label(row("p" to "0"), SavedMacs()))
        assertEquals(RowLabel.Paired(saved), RowPolicy.label(row("p" to "0", "r" to tag), SavedMacs(listOf(saved))))
    }

    // iOS's DiscoveryPolicy.rowDoor: a look-alike that takes a saved Mac's name proves itself with the code.

    private val known = saved.copy(bonjourName = "Studio")
    private val otherTag = RecognitionTag.make(ByteArray(32) { 9 }, ByteArray(6))

    @Test fun anOpenDoorUnderASavedMacsNameWithAnotherTagAsks() =
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(row("p" to "0", "r" to otherTag), SavedMacs(listOf(known))))

    @Test fun anOpenDoorUnderASavedMacsNameWithNoTagAsks() {
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(row("p" to "0"), SavedMacs(listOf(known))))
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(row("p" to "0", "r" to null), SavedMacs(listOf(known))))
    }

    @Test fun aRevokedMacsNameCountsToo() =
        assertEquals(
            RowLabel.NotPaired(null),
            RowPolicy.label(row("p" to "0", "r" to otherTag), SavedMacs(listOf(known.copy(revoked = true)))),
        )

    @Test fun anOpenDoorUnderAnotherNameIsOpen() {
        assertEquals(RowLabel.Open, RowPolicy.label(FoundRow("Studio (2)", mapOf("p" to "0", "r" to otherTag)), SavedMacs(listOf(known))))
        // A saved Mac whose Bonjour name was never learned (paired by address) names no row.
        assertEquals(RowLabel.Open, RowPolicy.label(row("p" to "0", "r" to otherTag), SavedMacs(listOf(saved))))
    }

    @Test fun theSavedMacsOwnTagOnAnOpenDoorUnderItsNameIsPaired() =
        assertEquals(RowLabel.Paired(known), RowPolicy.label(row("p" to "0", "r" to tag), SavedMacs(listOf(known))))

    @Test fun aMacThatRemovedThisDeviceAsksPinnedOnAnOpenDoorToo() {
        val revoked = known.copy(revoked = true)
        assertEquals(RowLabel.NotPaired(revoked), RowPolicy.label(row("p" to "0", "r" to tag), SavedMacs(listOf(revoked))))
    }
}
