package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.policy.ConnectRows
import io.github.cuongnq93.vyu.protocol.policy.FoundRow
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy
import io.github.cuongnq93.vyu.protocol.policy.RowLabel
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import io.github.cuongnq93.vyu.protocol.saved.hostPort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectRowsTest {
    private fun mac(id: String, key: Int, pairedAt: Double, lastConnectedAt: Double? = null, lastWorked: String? = "192.168.1.20:7455") = SavedMac(
        macID = id, fingerprint = Base64Url.encode(ByteArray(32) { key.toByte() }), name = "Mac $id",
        recognitionKey = Base64Url.encode(ByteArray(32) { key.toByte() }), pairedAt = pairedAt,
        lastConnectedAt = lastConnectedAt, lastWorked = lastWorked,
    )

    private fun tagOf(mac: SavedMac) = RecognitionTag.make(mac.recognitionKeyBytes, ByteArray(6) { 7 })

    private val studio = mac("S", 3, pairedAt = 10.0)
    private val air = mac("A", 4, pairedAt = 5.0, lastConnectedAt = 30.0)
    private val mini = mac("M", 5, pairedAt = 40.0)

    @Test fun networkRowsComeFirstInTheBrowsersOrderWithTheirLabels() {
        val found = listOf(FoundRow("Mini", mapOf("p" to "1")), FoundRow("Studio", mapOf("p" to "1", "r" to tagOf(studio))))
        assertEquals(
            listOf(ConnectRows.Row.Lan(found[0], RowLabel.NotPaired(null)), ConnectRows.Row.Lan(found[1], RowLabel.Paired(studio))),
            ConnectRows.rows(found, SavedMacs(listOf(studio)), browsingForMs = 60_000),
        )
    }

    @Test fun aSavedMacTheNetworkDoesNotListIsARemoteRowAfterThreeSeconds() {
        val saved = SavedMacs(listOf(studio))
        assertEquals(emptyList<ConnectRows.Row>(), ConnectRows.rows(emptyList(), saved, browsingForMs = 0))
        assertEquals(emptyList<ConnectRows.Row>(), ConnectRows.rows(emptyList(), saved, browsingForMs = 2_999))
        assertEquals(listOf(ConnectRows.Row.Remote(studio)), ConnectRows.rows(emptyList(), saved, browsingForMs = 3_000))
    }

    @Test fun onlyTheMacsOwnTagHidesItsSavedRow() {
        // Its name, or another Mac's tag, proves nothing: the saved row stays.
        val found = listOf(FoundRow("Mac S", mapOf("p" to "1")), FoundRow("Other", mapOf("p" to "1", "r" to tagOf(air))))
        assertEquals(
            listOf(ConnectRows.Row.Lan(found[0], RowLabel.NotPaired(null)), ConnectRows.Row.Lan(found[1], RowLabel.NotPaired(null)), ConnectRows.Row.Remote(studio)),
            ConnectRows.rows(found, SavedMacs(listOf(studio)), browsingForMs = 3_000),
        )
    }

    @Test fun aMacWithNothingToDialOrThatRemovedThisDeviceHasNoRemoteRow() {
        val saved = SavedMacs(listOf(studio.copy(lastWorked = null, worked = emptyList(), addresses = emptyList()), air.copy(revoked = true)))
        assertEquals(emptyList<ConnectRows.Row>(), ConnectRows.rows(emptyList(), saved, browsingForMs = 3_000))
    }

    @Test fun savedRowsAreTheMostRecentlyConnectedFirst() =
        // studio: paired at 10, never connected since; air: connected at 30; mini: paired at 40.
        assertEquals(
            listOf(ConnectRows.Row.Remote(mini), ConnectRows.Row.Remote(air), ConnectRows.Row.Remote(studio)),
            ConnectRows.rows(emptyList(), SavedMacs(listOf(studio, air, mini)), browsingForMs = 3_000),
        )

    private fun dials(m: SavedMac) = RemoteDialPolicy.candidatesFor(m, emptyList()).map { it.host to it.port }

    @Test fun aSavedRowDialsEveryAddressThatWorkedInRemoteDialPolicysOrder() {
        // Paired at home (192.168.1.20:7455), then reached on a scoped link-local address, then through Tailscale's name.
        val m = studio.reachedAt(hostPort("fe80::1%wlan0", 51711)).reachedAt("mac.example.ts.net:7455")
        assertEquals(listOf("mac.example.ts.net" to 7455, "fe80::1%wlan0" to 51711, "192.168.1.20" to 7455), dials(m))
        assertEquals(listOf("::1" to 7455, "100.101.102.103" to 7455), dials(studio.copy(worked = listOf("[::1]:7455", "100.101.102.103:7455"))))
    }

    @Test fun aRecordFromBeforeTheListDialsWhereItLastWorked() {
        assertEquals(listOf("192.168.1.20" to 7455), dials(studio))
        assertEquals(listOf("::1" to 7455), dials(studio.copy(lastWorked = "[::1]:7455")))
    }

    @Test fun anAddressThatDoesNotReadIsSkippedAndARepeatIsDialedOnce() {
        val m = studio.copy(worked = listOf("host:x", "10.0.0.2:7455", "[::1]", "[::1]:7455", "10.0.0.2:7455", "mac.local:7455"))
        assertEquals(listOf("::1" to 7455, "10.0.0.2" to 7455, "mac.local" to 7455), dials(m))
        for (bad in listOf("", "192.168.1.20", "[::1]", "fe80::1:7455", "host:0", "host:65536", "host:x", ":7455", "[]:7455", "host:123456")) {
            assertEquals("worked $bad", emptyList<Pair<String, Int>>(), dials(studio.copy(lastWorked = bad, worked = listOf(bad))))
        }
    }

    @Test fun anIPv6HostWrittenTwoWaysIsDialedOnce() {
        val m = studio.copy(worked = listOf("[fe80::1%wlan0]:7455", "[FE80:0:0:0:0:0:0:0001%wlan0]:7455", "[fe80::0001]:7455"))
        assertEquals(listOf("fe80::1%wlan0" to 7455, "fe80::0001" to 7455), dials(m))
    }

    @Test fun aMacNeverReachedHasNothingToDial() {
        assertEquals(emptyList<Pair<String, Int>>(), dials(studio.copy(lastWorked = null)))
        assertEquals(emptyList<Pair<String, Int>>(), dials(studio.copy(lastWorked = null, worked = emptyList())))
    }
}
