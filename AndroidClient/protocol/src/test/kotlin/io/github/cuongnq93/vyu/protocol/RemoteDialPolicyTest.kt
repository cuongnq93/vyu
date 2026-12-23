package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.client.ClosedAfterHandshakeException
import io.github.cuongnq93.vyu.protocol.model.Goodbye
import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.policy.LocalIPv4
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy.Candidate
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy.End
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy.Failure
import io.github.cuongnq93.vyu.protocol.policy.RemoteRoute
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RemoteDialPolicy.swift's rules on the cases of Tests/checks/remote-rules, as Android words its ends. */
class RemoteDialPolicyTest {
    private val R = RemoteDialPolicy
    private fun a(host: String, kind: String, via: String, port: Int? = null) = MacAddress(host, port, kind, via)
    private val mac = listOf(
        a("192.168.1.20", "lan", "Wi-Fi"), a("mac-mini.tail1234.ts.net", "vpn", "Tailscale"), a("100.101.102.103", "vpn", "Tailscale"),
        a("fd7a:115c:a1e0::1234", "vpn", "Tailscale"), a("10.0.5.9", "lan", "Ethernet"), a("home.example.net", "internet", "Address name", port = 17455),
        a("203.0.113.9", "internet", "Router"), a("2001:db8::20", "internet", "IPv6"), a("100.101.102.103", "vpn", "Tailscale"),
    )
    private val home = listOf(LocalIPv4(listOf(192, 168, 1, 77), 24))
    private fun List<Candidate>.hp() = map { "${it.host}:${it.port}" }

    @Test fun theOrder() = assertEquals(
        listOf("mac-mini.tail1234.ts.net:7455", "100.101.102.103:7455", "fd7a:115c:a1e0::1234:7455", "192.168.1.20:7455",
            "home.example.net:17455", "203.0.113.9:7455", "2001:db8::20:7455", "10.0.5.9:7455"),
        R.order(mac, 7455, null, home).hp(),
    )

    @Test fun awayTheLanAddressesGoLast() =
        assertEquals(listOf("192.168.1.20", "10.0.5.9"), R.order(mac, 7455, null, listOf(LocalIPv4(listOf(172, 20, 10, 2), 28))).map { it.host }.takeLast(2))

    @Test fun theAddressThatLastWorkedFirst() {
        assertEquals("203.0.113.9", R.order(mac, 7455, "203.0.113.9:7455", home).first().host)
        assertEquals(R.order(mac, 7455, null, home).hp(), R.order(mac, 7455, "1.2.3.4:7455", home).hp())
    }

    @Test fun theMacsPortForAddressesWithoutOne() = assertEquals(7460, R.order(listOf(a("100.64.0.1", "vpn", "Tailscale")), 7460, null, emptyList()).first().port)

    @Test fun aTestHostsLoopbackFirst() = assertEquals(
        listOf("127.0.0.1", "100.64.0.2", "192.168.1.20"),
        R.order(listOf(a("100.64.0.2", "vpn", "Tailscale"), a("127.0.0.1", "lan", "This Mac"), a("192.168.1.20", "lan", "Wi-Fi")), 7455, null, home).map { it.host },
    )

    @Test fun aTailscaleShapedAddressSavedAsInternetIsAVpnAddress() =
        assertEquals("100.100.1.1", R.order(listOf(a("203.0.113.9", "internet", "Router"), a("100.100.1.1", "internet", "")), 7455, null, emptyList()).first().host)

    @Test fun tailscaleShapes() {
        assertTrue(R.isVPNAddress("100.64.0.1") && R.isVPNAddress("100.127.255.254") && !R.isVPNAddress("100.128.0.1"))
        assertTrue(!R.isVPNAddress("100.63.255.255") && R.isVPNAddress("fd7a:115c:a1e0::9") && R.isVPNAddress("Mac.Tail1.TS.net"))
        assertFalse(R.isVPNAddress("ts.net.example.com"))
    }

    @Test fun kindsOfAddressesWithoutOne() {
        for ((host, kind) in listOf("192.168.0.4" to "lan", "10.1.2.3" to "lan", "172.31.0.1" to "lan", "172.32.0.1" to "internet",
            "203.0.113.9" to "internet", "127.0.0.1" to "lan", "fd12::1" to "lan", "2001:db8::1" to "internet", "100.90.1.1" to "vpn",
            "home.example.net" to "internet", "studio.local" to "lan")) assertEquals(host, kind, R.kind(host))
    }

    @Test fun sharedSubnet() {
        assertTrue(RemoteDialPolicy.IPv4.sameNetwork(intArrayOf(192, 168, 1, 20), intArrayOf(192, 168, 1, 77), 24))
        assertFalse(RemoteDialPolicy.IPv4.sameNetwork(intArrayOf(192, 168, 2, 20), intArrayOf(192, 168, 1, 77), 24))
        assertTrue(RemoteDialPolicy.IPv4.sameNetwork(intArrayOf(10, 1, 200, 3), intArrayOf(10, 1, 7, 9), 16))
        assertFalse(RemoteDialPolicy.IPv4.sameNetwork(intArrayOf(10, 1, 2, 3), intArrayOf(10, 1, 2, 3), 0))
    }

    private val vpnC = Candidate("100.101.102.103", 7455, "vpn", "Tailscale")
    private val tsName = Candidate("mac.tail1.ts.net", 7455, "vpn", "Tailscale")
    private val lanC = Candidate("192.168.1.20", 7455, "lan", "Wi-Fi")
    private val netC = Candidate("203.0.113.9", 7455, "internet", "Router")
    private val nameC = Candidate("home.example.net", 7455, "internet", "Address name")

    @Test fun failures() {
        assertEquals(Failure.WRONG_MAC, R.classify(End.WrongKey, vpnC, true))
        assertEquals(Failure.WRONG_MAC, R.classify(End.WrongKey, netC, false))
        assertNull(R.classify(End.WrongKey, lanC, false)) // a stranger at a LAN number, not a wrong Mac
        assertEquals(Failure.REVOKED, R.classify(End.KeyRefused, vpnC, true))
        assertEquals(Failure.REVOKED, R.classify(End.Goodbye(Goodbye.REMOVED), netC, null))
        assertEquals(Failure.DROPPED, R.classify(End.ClosedAfterHandshake, vpnC, true))
        assertEquals(Failure.REFUSED, R.classify(End.Refused, netC, false))
        assertEquals(Failure.REFUSED, R.classify(End.Reset, vpnC, true))
        assertEquals(Failure.REMOTE_OFF, R.classify(End.Goodbye(Goodbye.REMOTE_OFF), vpnC, true))
        assertEquals(Failure.BUSY, R.classify(End.Goodbye(Goodbye.BUSY), vpnC, true))
        assertEquals(Failure.REFUSED, R.classify(End.Goodbye(Goodbye.INTERNET_OFF), netC, null))
        assertEquals(Failure.NAME_NOT_FOUND, R.classify(End.NameNotFound, nameC, null))
        assertEquals(Failure.VPN_OFF, R.classify(End.NameNotFound, tsName, null))
        assertEquals(Failure.NOT_VYU, R.classify(End.NotVyu, netC, null))
        assertEquals(Failure.NO_ANSWER, R.classify(End.Timeout, netC, false))
        assertEquals(Failure.VPN_OFF, R.classify(End.Timeout, vpnC, false))
        assertEquals(Failure.NO_ANSWER, R.classify(End.Unreachable, vpnC, true))
        assertEquals(Failure.NO_ANSWER, R.classify(End.Unreachable, vpnC, null))
        assertEquals(Failure.NO_ANSWER, R.classify(End.NoWindowList, netC, null))
        assertEquals(Failure.NO_ANSWER, R.classify(End.Other, netC, null))
    }

    @Test fun priority() {
        assertEquals(Failure.WRONG_MAC, R.worst(listOf(Failure.NO_ANSWER, Failure.WRONG_MAC, Failure.REFUSED)))
        assertEquals(Failure.REFUSED, R.worst(listOf(Failure.NOT_VYU, Failure.REFUSED)))
        assertEquals(Failure.VPN_OFF, R.worst(listOf(Failure.NAME_NOT_FOUND, Failure.VPN_OFF)))
        assertEquals(Failure.REVOKED, R.worst(listOf(Failure.REVOKED, Failure.REFUSED, Failure.DROPPED)))
        assertEquals(Failure.DROPPED, R.worst(listOf(Failure.DROPPED, Failure.NO_ANSWER)))
        assertNull(R.worst(emptyList()))
    }

    @Test fun javaEndsAsEnds() {
        assertEquals(End.WrongKey, End.of(PinMismatchException(ByteArray(32), null)))
        assertEquals(End.ClosedAfterHandshake, End.of(ClosedAfterHandshakeException(IOException("eof"))))
        assertEquals(End.KeyRefused, End.of(SSLHandshakeException("Received fatal alert: certificate_unknown")))
        assertEquals(End.NotVyu, End.of(VyuTls.AlpnMismatchException("sill/1", null)))
        assertEquals(End.NotVyu, End.of(SSLHandshakeException("Received fatal alert: handshake_failure")))
        assertEquals(End.NameNotFound, End.of(UnknownHostException("mac.tail1.ts.net")))
        assertEquals(End.Refused, End.of(ConnectException("failed to connect to /100.64.0.9 (port 7455): isConnected failed: ECONNREFUSED (Connection refused)")))
        assertEquals(End.Timeout, End.of(ConnectException("failed to connect to /100.64.0.9 (port 7455) after 10000ms: isConnected failed: ETIMEDOUT")))
        assertEquals(End.Unreachable, End.of(ConnectException("failed to connect: isConnected failed: ENETUNREACH (Network is unreachable)")))
        assertEquals(End.Unreachable, End.of(NoRouteToHostException("No route to host")))
        assertEquals(End.Timeout, End.of(SocketTimeoutException("connect timed out")))
        assertEquals(End.Reset, End.of(SocketException("Connection reset")))
        assertEquals(End.Other, End.of(IOException("something else")))
    }

    @Test fun routes() {
        assertEquals(RemoteRoute.Vpn("Tailscale"), RemoteRoute.of(vpnC, usedTunnel = true))
        assertEquals(RemoteRoute.Vpn(null), RemoteRoute.of(Candidate("10.8.0.6", 7455, "lan", ""), usedTunnel = true))
        assertEquals(RemoteRoute.Vpn(null), RemoteRoute.of(Candidate("10.8.0.6", 7455, "vpn", "VPN (utun4)"), usedTunnel = true))
        assertEquals(RemoteRoute.Internet, RemoteRoute.of(netC, usedTunnel = false))
        assertEquals(RemoteRoute.ByAddress, RemoteRoute.of(lanC, usedTunnel = false))
        assertFalse(RemoteRoute.ByAddress.capsFrameRate)
        assertTrue(RemoteRoute.Internet.capsFrameRate)
        assertTrue(RemoteRoute.isTunnelInterface("tun0") && RemoteRoute.isTunnelInterface("ppp0") && RemoteRoute.isTunnelInterface("wg0"))
        assertFalse(RemoteRoute.isTunnelInterface("wlan0") || RemoteRoute.isTunnelInterface(null) || RemoteRoute.isTunnelInterface("rmnet_data0"))
    }

    @Test fun vpnLabels() {
        assertEquals("Tailscale", R.vpnLabel(vpnC))
        assertEquals("Tailscale", R.vpnLabel(Candidate("100.64.0.9", 7455, "internet", "")))
        assertEquals("Home WireGuard", R.vpnLabel(Candidate("10.8.0.6", 7455, "vpn", "Home WireGuard")))
        assertNull(R.vpnLabel(Candidate("10.8.0.6", 7455, "vpn", "VPN (utun4)")))
        assertNull(R.vpnLabel(netC))
    }

    @Test fun aSavedMacsCandidatesAreItsKind18AddressesAndWhereItWasReached() {
        val m = SavedMac("M", Base64Url.encode(ByteArray(32) { 1 }), "Studio", Base64Url.encode(ByteArray(32)), pairedAt = 1.0, remotePort = 7460,
            addresses = listOf(a("100.64.0.9", "vpn", "Tailscale")), lastWorked = "192.168.1.9:51234", worked = listOf("192.168.1.9:51234", "[fd7a:115c:a1e0::9]:7455"))
        val c = R.candidatesFor(m, home)
        assertEquals(listOf("192.168.1.9:51234", "100.64.0.9:7460", "fd7a:115c:a1e0::9:7455"), c.hp())
        assertEquals("Tailscale", c[2].via)
    }

    @Test fun aLinksCandidatesTakeItsPort() {
        val link = (io.github.cuongnq93.vyu.protocol.pairing.PairLink.parse(
            "vyu://pair?v=1&m=${io.github.cuongnq93.vyu.protocol.pairing.MacId.make(ByteArray(32) { 7 })}&k=${Base64Url.encode(ByteArray(32) { 7 })}&s=${Base64Url.encode(ByteArray(16))}&n=Studio&p=7460&a=192.168.1.9&a=100.64.0.9:7455",
        ) as Outcome.Ok).value
        assertEquals(listOf("100.64.0.9:7455", "192.168.1.9:7460"), R.linkCandidates(link, home).hp())
    }

    @Test fun midHandshakeClosesAreRefused() {
        for (m in listOf("Connection closed by peer", "Unexpected end of stream", "The Mac terminated the handshake", "CONNECTION CLOSED BY PEER"))
            assertEquals(m, End.Refused, End.of(SSLHandshakeException(m)))
    }

    @Test fun silenceAtAVpnAddressWithTheVpnOffIsVpnOff() {
        assertEquals(Failure.VPN_OFF, R.classify(End.Unreachable, vpnC, false))
        assertEquals(Failure.VPN_OFF, R.classify(End.NoWindowList, vpnC, false))
        assertEquals(Failure.VPN_OFF, R.classify(End.NameNotFound, Candidate("x.ts.net.", 7455, "vpn", "Tailscale"), null))
    }

    @Test fun loopbackV6IsFirstAndKeyed() {
        val c = R.order(listOf(a("100.64.0.2", "vpn", "Tailscale"), a("::1", "lan", "This Mac")), 7455, null, emptyList())
        assertEquals("::1", c.first().host)
        assertEquals("[::1]:7455", c.first().key)
        assertEquals("[::1]:7455", R.order(listOf(a("::1", "lan", "This Mac")), 7455, "[::1]:7455", emptyList()).first().key)
    }

    @Test fun duplicatesByCaseOrExplicitPortAreOnce() {
        val c = R.order(listOf(a("Mac.Tail1.TS.net", "vpn", "Tailscale"), a("mac.tail1.ts.net", "vpn", "Tailscale", port = 7455)), 7455, null, emptyList())
        assertEquals(1, c.size)
    }

    private fun key(b: Int) = ByteArray(32) { b.toByte() }

    @Test fun takesKeyTakesThePinnedKey() = assertTrue(R.takesKey(key(1), key(1)))

    @Test fun takesKeyComparesByContent() = assertTrue(R.takesKey(key(1).copyOf(), key(1).copyOf()))

    @Test fun takesKeyRefusesAnyOtherKey() {
        assertFalse(R.takesKey(key(2), key(1))) // another saved Mac's key
        val sameName = key(1).also { it[31] = 9 }
        assertFalse(R.takesKey(sameName, key(1))) // a key of the same name
    }

    @Test fun takesKeyRefusesNullKey() = assertFalse(R.takesKey(null, key(1)))

    @Test fun takesKeyWithoutAPinTakesAnyKeyButNone() {
        assertTrue(R.takesKey(key(3), null))
        assertFalse(R.takesKey(null, null))
    }

    @Test fun anIPv6HostWrittenTwoWaysIsOneCandidate() {
        val c = R.order(listOf(a("fe80::1", "lan", ""), a("FE80:0000::0001", "lan", ""), a("fe80:0:0:0:0:0:0:1", "lan", ""), a("fe80::1%wlan0", "lan", "")), 7455, null, emptyList())
        assertEquals(listOf("fe80::1", "fe80::1%wlan0"), c.map { it.host })
        // Another port is another candidate.
        assertEquals(2, R.order(listOf(a("2001:db8::1", "internet", ""), a("2001:DB8:0::1", "internet", "", port = 7460)), 7455, null, emptyList()).size)
        // An embedded IPv4 tail reads as its two groups.
        assertEquals(1, R.order(listOf(a("::ffff:10.0.0.1", "lan", ""), a("::ffff:a00:1", "lan", "")), 7455, null, emptyList()).size)
    }

    @Test fun canonicalHosts() {
        assertEquals("fe80:0:0:0:0:0:0:1", io.github.cuongnq93.vyu.protocol.saved.canonicalHost("FE80::0001"))
        assertEquals("fe80:0:0:0:0:0:0:1%wlan0", io.github.cuongnq93.vyu.protocol.saved.canonicalHost("fe80::1%wlan0"))
        assertEquals("0:0:0:0:0:0:0:1", io.github.cuongnq93.vyu.protocol.saved.canonicalHost("::1"))
        assertEquals("mac.local", io.github.cuongnq93.vyu.protocol.saved.canonicalHost("Mac.Local"))
        // What does not read as IPv6 is only lower-cased.
        for (odd in listOf("fe80:::1", "1::2::3", "12345::1", "g::1", "1:2:3:4:5:6:7:8:9")) assertEquals(odd, io.github.cuongnq93.vyu.protocol.saved.canonicalHost(odd))
    }
}
