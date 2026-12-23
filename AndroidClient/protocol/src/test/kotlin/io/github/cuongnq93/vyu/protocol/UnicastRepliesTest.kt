package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.discovery.UnicastReplies
import io.github.cuongnq93.vyu.protocol.discovery.UnicastReplies.Subnet
import java.net.Inet6Address
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnicastRepliesTest {
    private fun ip(text: String): InetAddress = InetAddress.getByName(text)

    /** A phone on a home Wi-Fi: 192.168.1.23/24, a global /64 and its link-local address. */
    private val home = listOf(
        Subnet(ip("192.168.1.23"), 24),
        Subnet(ip("2001:db8:1:2::23"), 64),
        Subnet(ip("fe80::1c2d:3e4f:5a6b:7c8d"), 64),
    )

    @Test fun aMacOnThisNetworkIsRead() {
        assertTrue(UnicastReplies.fromThisNetwork(ip("192.168.1.57"), home))
        assertTrue(UnicastReplies.fromThisNetwork(ip("192.168.1.0"), home))
        assertTrue(UnicastReplies.fromThisNetwork(ip("192.168.1.255"), home))
        assertTrue(UnicastReplies.fromThisNetwork(ip("2001:db8:1:2:aaaa:bbbb:cccc:dddd"), home))
    }

    @Test fun aSourceBeyondThisNetworkIsNot() {
        assertFalse(UnicastReplies.fromThisNetwork(ip("192.168.2.57"), home))
        assertFalse(UnicastReplies.fromThisNetwork(ip("10.0.0.1"), home))
        assertFalse(UnicastReplies.fromThisNetwork(ip("8.8.8.8"), home))
        assertFalse(UnicastReplies.fromThisNetwork(ip("2001:db8:1:3::57"), home))
        assertFalse(UnicastReplies.fromThisNetwork(ip("127.0.0.1"), home))
        assertFalse(UnicastReplies.fromThisNetwork(ip("::1"), home))
    }

    @Test fun aLinkLocalSourceIsReadOnAnyNetwork() {
        for (subnets in listOf(home, emptyList())) {
            assertTrue(UnicastReplies.fromThisNetwork(ip("169.254.10.20"), subnets))
            assertTrue(UnicastReplies.fromThisNetwork(ip("fe80::189b:a001:b188:12b1"), subnets))
            assertTrue(UnicastReplies.fromThisNetwork(ip("febf::1"), subnets))
            assertFalse(UnicastReplies.fromThisNetwork(ip("fec0::1"), subnets))
            assertFalse(UnicastReplies.fromThisNetwork(ip("169.253.10.20"), subnets))
        }
    }

    @Test fun withNoSubnetKnownOnlyLinkLocalIsRead() {
        assertFalse(UnicastReplies.fromThisNetwork(ip("192.168.1.57"), emptyList()))
    }

    @Test fun aPrefixThatIsNotWholeBytes() {
        // 10.20.32.0/20 runs to 10.20.47.255.
        val subnets = listOf(Subnet(ip("10.20.33.4"), 20))
        assertTrue(UnicastReplies.fromThisNetwork(ip("10.20.32.0"), subnets))
        assertTrue(UnicastReplies.fromThisNetwork(ip("10.20.47.255"), subnets))
        assertFalse(UnicastReplies.fromThisNetwork(ip("10.20.48.0"), subnets))
        assertFalse(UnicastReplies.fromThisNetwork(ip("10.20.31.255"), subnets))
        assertTrue(UnicastReplies.fromThisNetwork(ip("10.20.33.4"), listOf(Subnet(ip("10.20.33.4"), 32))))
        assertFalse(UnicastReplies.fromThisNetwork(ip("10.20.33.5"), listOf(Subnet(ip("10.20.33.4"), 32))))
    }

    @Test fun aPrefixLengthOutOfRangeMatchesNothing() {
        for (length in listOf(0, -1, 33, 200)) {
            assertFalse(UnicastReplies.fromThisNetwork(ip("192.168.1.57"), listOf(Subnet(ip("192.168.1.23"), length))))
        }
        assertFalse(UnicastReplies.fromThisNetwork(ip("2001:db8::1"), listOf(Subnet(ip("2001:db8::2"), 129))))
    }

    @Test fun anIpv4AddressWrittenAsIpv6IsTheIpv4One() {
        val mapped = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 192.toByte(), 168.toByte(), 1, 57)
        // InetAddress.getByAddress would give an Inet4Address; Inet6Address keeps it IPv6, as a socket might.
        val source = Inet6Address.getByAddress(null, mapped, -1)
        assertTrue(UnicastReplies.fromThisNetwork(source, home))
        val outside = Inet6Address.getByAddress(null, mapped.copyOf().also { it[14] = 2 }, -1)
        assertFalse(UnicastReplies.fromThisNetwork(outside, home))
    }

    @Test fun anIpv4SourceNeverMatchesAnIpv6Subnet() {
        assertFalse(UnicastReplies.fromThisNetwork(ip("32.1.13.184"), listOf(Subnet(ip("2001:db8::"), 32))))
    }

    private class H(val at: Long)

    @Test fun aNameHeardAgainKeepsItsPlace() {
        val heard = LinkedHashMap<String, H>()
        assertNull(UnicastReplies.heard(heard, "A", H(1)) { it.at })
        assertNull(UnicastReplies.heard(heard, "B", H(2)) { it.at })
        val before = UnicastReplies.heard(heard, "A", H(3)) { it.at }
        assertEquals(1L, before?.at)
        assertEquals(listOf("A", "B"), heard.keys.toList())
        assertEquals(3L, heard["A"]?.at)
    }

    @Test fun atMostThirtyTwoNamesTheOneHeardLongestAgoGoes() {
        assertEquals(32, UnicastReplies.MAX_HEARD)
        val heard = LinkedHashMap<String, H>()
        for (i in 1..32) UnicastReplies.heard(heard, "Mac$i", H(i.toLong())) { it.at }
        // The first Mac answers again: it is the newest now, though it stays first in order.
        UnicastReplies.heard(heard, "Mac1", H(100)) { it.at }
        UnicastReplies.heard(heard, "Fake1", H(101)) { it.at }
        assertEquals(32, heard.size)
        assertTrue("Mac1" in heard)
        assertFalse("Mac2" in heard)
        assertEquals("Mac1", heard.keys.first())
        assertEquals("Fake1", heard.keys.last())
    }

    @Test fun aFloodOfNamesKeepsThirtyTwo() {
        val heard = LinkedHashMap<String, H>()
        for (i in 1..10_000) UnicastReplies.heard(heard, "Fake$i", H(i.toLong())) { it.at }
        assertEquals(UnicastReplies.MAX_HEARD, heard.size)
        assertEquals((9_969..10_000).map { "Fake$it" }, heard.keys.toList())
    }

    private val wifi = UnicastReplies.NetworkFacts(wifi = true, vpn = false)
    private val vpnOverWifi = UnicastReplies.NetworkFacts(wifi = true, vpn = true)
    private val cellular = UnicastReplies.NetworkFacts(wifi = false, vpn = false)

    @Test fun theActiveWifiWhenItIsOne() = assertEquals(0, UnicastReplies.wifiNetwork(listOf(wifi, cellular)))

    @Test fun aVpnOverWifiIsNeverChosenTheWifiUnderItIs() {
        // Tailscale on: the active network is the VPN, which reports Wi-Fi as its transport.
        assertEquals(1, UnicastReplies.wifiNetwork(listOf(vpnOverWifi, wifi, cellular)))
        assertEquals(2, UnicastReplies.wifiNetwork(listOf(vpnOverWifi, cellular, wifi)))
    }

    @Test fun noWifiThatIsNotAVpnIsNone() {
        assertNull(UnicastReplies.wifiNetwork(listOf(vpnOverWifi, cellular)))
        assertNull(UnicastReplies.wifiNetwork(listOf(cellular)))
        assertNull(UnicastReplies.wifiNetwork(emptyList()))
    }
}
