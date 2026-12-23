package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.policy.LocalIPv4
import io.github.cuongnq93.vyu.protocol.policy.LocalIPv6
import io.github.cuongnq93.vyu.protocol.policy.ReconnectPolicy
import io.github.cuongnq93.vyu.protocol.policy.ReconnectPolicy.AfterRemoteFailure
import io.github.cuongnq93.vyu.protocol.policy.ReconnectPolicy.Look
import io.github.cuongnq93.vyu.protocol.policy.ReconnectPolicy.Next
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy.Failure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.net.InetAddress
import org.junit.Test

/** The reconnect's look (iOSClient/StreamClient+Remote.swift's reconnectIfListed, DiscoveryPolicy.swift's remoteDialDue). */
class ReconnectNextTest {
    /** A saved Mac lost at 0 ms, not listed, its row gone long ago, at home on Wi-Fi. */
    private val saved = Look(
        listed = false, rowDials = 0, lastRowDialAtMs = null, remoteAllowed = true, saved = true, revoked = false, guest = false,
        hasCandidates = true, suspected = false, lastWasAway = false, remoteFromMs = 0, nextRemoteAtMs = 0, pathChanged = false, goneAtMs = null, nowMs = 0,
    )

    @Test fun aListedMacIsDialedAtHomeAtOnce() {
        val d = ReconnectPolicy.next(saved.copy(listed = true))
        assertEquals(Next.DialRow, d.next)
        assertTrue(d.remoteAllowed)
    }

    @Test fun rowDialsFollowTheHomeScheduleAndStopAfterTwelve() {
        val listed = saved.copy(listed = true, rowDials = 1, lastRowDialAtMs = 1_000, nowMs = 2_000)
        assertEquals(Next.WaitRow(6_000), ReconnectPolicy.next(listed).next)
        assertEquals(Next.DialRow, ReconnectPolicy.next(listed.copy(nowMs = 6_000)).next)
        assertEquals(Next.Stop, ReconnectPolicy.next(listed.copy(rowDials = ReconnectPolicy.MAX_DIALS)).next)
    }

    @Test fun aSavedMacNotListedWaitsForTheLossThenDialsFromAfar() {
        assertEquals(Next.WaitRemote(3_000), ReconnectPolicy.next(saved).next)
        assertEquals(Next.DialRemote, ReconnectPolicy.next(saved.copy(nowMs = 3_000)).next)
        // Its row went 2 s ago: 10 s after that, unless this device's path changed since.
        val blink = saved.copy(goneAtMs = 1_000, nowMs = 3_000)
        assertEquals(Next.WaitRemote(11_000), ReconnectPolicy.next(blink).next)
        assertEquals(Next.DialRemote, ReconnectPolicy.next(blink.copy(pathChanged = true)).next)
    }

    @Test fun aFailedRemoteDialWaitsForItsRetry() =
        assertEquals(Next.WaitRemote(9_000), ReconnectPolicy.next(saved.copy(nextRemoteAtMs = 9_000, nowMs = 5_000)).next)

    /** #3: remote dials count toward no row dial, so the line and the stop are the rows' alone. */
    @Test fun remoteAttemptsLeaveTheRowCountAlone() {
        val d = ReconnectPolicy.next(saved.copy(nowMs = 50_000, nextRemoteAtMs = 40_000))
        assertEquals(Next.DialRemote, d.next)
        assertEquals(ReconnectPolicy.Line.RECONNECTING, ReconnectPolicy.line(0))
    }

    /** #2, #5: the window's end only ends remote dials; the rows are still watched, and a Mac back on the LAN reconnects. */
    @Test fun theRemoteWindowsEndKeepsTheRows() {
        val late = saved.copy(nowMs = ReconnectPolicy.REMOTE_WINDOW_MS)
        val d = ReconnectPolicy.next(late)
        assertFalse(d.remoteAllowed)
        assertEquals(Next.DialLast, d.next) // a session at home: its last address on the home schedule
        val away = ReconnectPolicy.next(late.copy(lastWasAway = true))
        assertFalse(away.remoteAllowed)
        assertEquals(Next.WaitForRow, away.next)
        // Back on the LAN after 2 minutes: dialed at home.
        assertEquals(Next.DialRow, ReconnectPolicy.next(late.copy(listed = true, remoteAllowed = false, nowMs = 125_000)).next)
    }

    @Test fun aDueTimeAtOrPastTheWindowsEndEndsRemoteDials() {
        val d = ReconnectPolicy.next(saved.copy(goneAtMs = 115_000, nowMs = 116_000, lastWasAway = true))
        assertFalse(d.remoteAllowed)
        assertEquals(Next.WaitForRow, d.next)
        val retry = ReconnectPolicy.next(saved.copy(nextRemoteAtMs = ReconnectPolicy.REMOTE_WINDOW_MS, nowMs = 115_000, lastWasAway = true))
        assertFalse(retry.remoteAllowed)
        assertEquals(Next.WaitForRow, retry.next)
    }

    /** #1: a session that was away never redials its last (remote) address once remote dials are off. */
    @Test fun aRemoteSessionEndedByRemoteOffWaitsForARow() {
        val d = ReconnectPolicy.next(saved.copy(remoteAllowed = false, lastWasAway = true, nowMs = 10_000))
        assertEquals(Next.WaitForRow, d.next)
        assertEquals(Next.DialRow, ReconnectPolicy.next(saved.copy(remoteAllowed = false, lastWasAway = true, listed = true)).next)
    }

    @Test fun aGuestAtARemoteAddressIsNeverDialedByItself() {
        val guest = saved.copy(saved = false, guest = true, remoteAllowed = false, lastWasAway = true)
        assertEquals(Next.WaitForRow, ReconnectPolicy.next(guest).next)
        // Even were remote dials asked for: a guest is never dialed from afar.
        val asked = ReconnectPolicy.next(guest.copy(remoteAllowed = true, nowMs = 5_000))
        assertEquals(Next.WaitForRow, asked.next)
        assertFalse(asked.remoteAllowed)
        // A guest on this network: its last address, on the home schedule.
        assertEquals(Next.DialLast, ReconnectPolicy.next(guest.copy(lastWasAway = false)).next)
    }

    @Test fun aRevokedMacOrOneWithNothingToDialIsNotDialedFromAfar() {
        assertEquals(Next.DialLast, ReconnectPolicy.next(saved.copy(revoked = true, nowMs = 5_000)).next)
        val none = ReconnectPolicy.next(saved.copy(hasCandidates = false, nowMs = 5_000, lastWasAway = true))
        assertEquals(Next.WaitForRow, none.next)
    }

    @Test fun anUnsavedMacAtHomeDialsItsLastAddressAndStops() {
        val open = saved.copy(saved = false, remoteAllowed = false)
        assertEquals(Next.DialLast, ReconnectPolicy.next(open).next)
        assertEquals(Next.WaitRow(5_500), ReconnectPolicy.next(open.copy(rowDials = 1, lastRowDialAtMs = 500, nowMs = 1_000)).next)
        assertEquals(Next.Stop, ReconnectPolicy.next(open.copy(rowDials = ReconnectPolicy.MAX_DIALS)).next)
    }

    /** #4 and the tap's: what a remote dial's failure does. */
    @Test fun aRemoteDialsFailure() {
        for (f in listOf(Failure.WRONG_MAC, Failure.REVOKED, Failure.REMOTE_OFF)) {
            assertEquals(AfterRemoteFailure.END_REMOTE, ReconnectPolicy.afterRemoteFailure(f, automatic = true, suspectedNow = false))
            assertEquals(AfterRemoteFailure.SAY_WHY, ReconnectPolicy.afterRemoteFailure(f, automatic = false, suspectedNow = false))
        }
        assertEquals(AfterRemoteFailure.SUSPECT, ReconnectPolicy.afterRemoteFailure(Failure.DROPPED, automatic = true, suspectedNow = true))
        assertEquals(AfterRemoteFailure.SUSPECT, ReconnectPolicy.afterRemoteFailure(Failure.DROPPED, automatic = false, suspectedNow = true))
        assertEquals(AfterRemoteFailure.RETRY, ReconnectPolicy.afterRemoteFailure(Failure.DROPPED, automatic = true, suspectedNow = false))
        assertEquals(AfterRemoteFailure.DIAL_AGAIN, ReconnectPolicy.afterRemoteFailure(Failure.DROPPED, automatic = false, suspectedNow = false))
        for (f in listOf(Failure.BUSY, Failure.REFUSED, Failure.VPN_OFF, Failure.NAME_NOT_FOUND, Failure.NOT_VYU, Failure.NO_ANSWER)) {
            assertEquals(AfterRemoteFailure.RETRY, ReconnectPolicy.afterRemoteFailure(f, automatic = true, suspectedNow = false))
            assertEquals(AfterRemoteFailure.SAY_WHY, ReconnectPolicy.afterRemoteFailure(f, automatic = false, suspectedNow = false))
        }
    }

    private val home4 = listOf(LocalIPv4(listOf(192, 168, 1, 77), 24))
    /** fd12:3456:789a:1::77/64, this device's ULA on the LAN. */
    private val home6 = listOf(LocalIPv6(InetAddress.getByName("fd12:3456:789a:1::77").address.map { it.toInt() and 0xFF }, 64))
    private fun away(address: InetAddress?, remote: Boolean = false, fromRow: Boolean = false) =
        ReconnectPolicy.wasAway(remote, fromRow, address, home4, home6)

    @Test fun aRemoteDialsOrARowsSessionIsDecidedByThat() {
        assertTrue(away(InetAddress.getByName("192.168.1.20"), remote = true))
        assertFalse(away(InetAddress.getByName("100.64.0.1"), fromRow = true))
    }

    @Test fun anIPv4AddressIsAtHomeOnOneOfThisDevicesSubnets() {
        assertFalse(away(InetAddress.getByName("192.168.1.20")))
        assertFalse(away(InetAddress.getByName("127.0.0.1")))
        assertFalse(away(InetAddress.getByName("169.254.3.4")))
        for (a in listOf("192.168.2.20", "10.0.0.2", "100.64.0.1", "203.0.113.9")) assertTrue(a, away(InetAddress.getByName(a)))
    }

    @Test fun anIPv6AddressIsAtHomeWhenLinkLocalOrOnOneOfThisDevicesPrefixes() {
        assertFalse(away(InetAddress.getByName("fe80::1")))
        assertFalse(away(InetAddress.getByName("::1")))
        assertFalse(away(InetAddress.getByName("fd12:3456:789a:1::20")))
        for (a in listOf("fd12:3456:789a:2::20", "fd7a:115c:a1e0::1", "2001:db8::1")) assertTrue(a, away(InetAddress.getByName(a)))
    }

    @Test fun aTypedNameIsDecidedByWhatItResolvedTo() {
        assertFalse(away(InetAddress.getByAddress("mac.lan", byteArrayOf(192.toByte(), 168.toByte(), 1, 20))))
        assertTrue(away(InetAddress.getByAddress("mac.tail1.ts.net", byteArrayOf(100, 64, 0, 1))))
        // Never resolved: away (a reconnect never dials it by itself).
        assertTrue(away(null))
    }

    @Test fun aSuspectedMacIsNotDialedFromAfar() {
        val d = ReconnectPolicy.next(saved.copy(suspected = true, nowMs = 5_000, lastWasAway = true))
        assertFalse(d.remoteAllowed)
        assertEquals(Next.WaitForRow, d.next)
    }

    /** A row listed afresh takes over from a remote dial with no window list yet, never from a dial at home. */
    @Test fun aRowListedAfreshTakesOverARemoteDial() {
        fun takes(afresh: Boolean = true, looked: Boolean = true, fg: Boolean = true, underWay: Boolean = false, remote: Boolean = false) =
            ReconnectPolicy.rowTakesOver(afresh, looked, fg, underWay, remote)
        assertTrue(takes())
        assertTrue(takes(underWay = true, remote = true))
        assertFalse(takes(underWay = true, remote = false))
        assertFalse(takes(afresh = false))
        assertFalse(takes(looked = false)) // a goodbye "quit"'s 3 s
        assertFalse(takes(fg = false))
    }
}
