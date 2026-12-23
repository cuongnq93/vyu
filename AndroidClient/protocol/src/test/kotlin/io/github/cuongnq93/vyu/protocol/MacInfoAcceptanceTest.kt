package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.model.MacInfo
import io.github.cuongnq93.vyu.protocol.model.SignedMacInfo
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.pairing.Spki
import io.github.cuongnq93.vyu.protocol.policy.MacInfoAcceptance
import io.github.cuongnq93.vyu.protocol.policy.MacInfoAcceptance.Verdict
import io.github.cuongnq93.vyu.protocol.policy.MacInfoAcceptance.Why
import io.github.cuongnq93.vyu.protocol.saved.SavedAddresses
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.applying
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacInfoAcceptanceTest {
    private class Signer {
        val pair: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val point: ByteArray = (pair.public as ECPublicKey).w.let { byteArrayOf(4) + it.affineX.fixed() + it.affineY.fixed() }
        val fingerprint: ByteArray = Spki.fingerprint(point)
        val macID: String = MacId.make(fingerprint)

        fun sign(info: MacInfo): SignedMacInfo {
            val bytes = WireJson.encode(info)
            val sig = Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(bytes); sign() }
            val b = Base64.getEncoder()
            return SignedMacInfo(b.encodeToString(bytes), b.encodeToString(point), b.encodeToString(sig))
        }

        private fun BigInteger.fixed(): ByteArray {
            val b = toByteArray()
            return when {
                b.size == 32 -> b
                b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
                else -> ByteArray(32 - b.size) + b
            }
        }
    }

    private val m = Signer()
    private fun a(host: String, kind: String = "vpn", via: String = "Tailscale") = MacAddress(host, null, kind, via)
    private val saved = SavedMac(m.macID, Base64Url.encode(m.fingerprint), "Studio", Base64Url.encode(ByteArray(32)), pairedAt = 1.0,
        addresses = listOf(a("100.64.0.1")), issuedAt = 70.0, remotePort = 7455)
    private fun info(issuedAt: Double = 71.0, remoteAccess: Boolean = true, addresses: List<MacAddress> = listOf(
        a("mac.tail1.ts.net"), a("fe80::1", "lan", "Wi-Fi"), a("169.254.3.4", "lan", "Wi-Fi"), a("127.0.0.1", "lan", "This Mac"), a("192.168.1.5", "lan", "Wi-Fi"),
    ), form: String? = "studio", name: String = "Studio\nPro", port: Int = 7460) =
        MacInfo(macID = m.macID, name = name, issuedAt = issuedAt, remoteAccess = remoteAccess, remotePort = port, internet = false, addresses = addresses, form = form)

    private fun judge(signed: SignedMacInfo = m.sign(info()), sessionFp: ByteArray = m.fingerprint, pin: ByteArray? = m.fingerprint,
                      mac: SavedMac? = saved, guest: Boolean = false, loopback: Boolean = false) =
        MacInfoAcceptance.judge(signed, sessionFp, pin, mac, guest, loopback)

    @Test fun aPinnedSavedSessionTakesItAndTheAddressesAreFiltered() {
        val v = judge() as Verdict.Accepted
        assertEquals(listOf("mac.tail1.ts.net", "192.168.1.5"), v.addresses.map { it.host })
        val next = saved.applying(v)
        assertEquals("Studio Pro", next.name)
        assertEquals(7460, next.remotePort)
        assertEquals("studio", next.form)
        assertEquals(71.0, next.issuedAt!!, 0.0)
        assertEquals(listOf("mac.tail1.ts.net", "192.168.1.5"), next.addresses.map { it.host })
    }

    @Test fun loopbackOnlyWhenAllowed() =
        assertTrue((judge(loopback = true) as Verdict.Accepted).addresses.any { it.host == "127.0.0.1" })

    @Test fun refusals() {
        assertEquals(Verdict.Refused(Why.GUEST), judge(guest = true))
        assertEquals(Verdict.Refused(Why.NO_SAVED_MAC), judge(mac = null))
        assertEquals(Verdict.Refused(Why.NOT_PINNED), judge(pin = null))
        assertEquals(Verdict.Refused(Why.NOT_PINNED), judge(pin = Signer().fingerprint))
        val tampered = m.sign(info()).let { s -> s.copy(sig = Base64.getEncoder().encodeToString(Base64.getDecoder().decode(s.sig).also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() })) }
        assertEquals(Verdict.Refused(Why.SIGNATURE), judge(signed = tampered))
        // Another Mac's key signed it: a good signature, but not this session's key.
        val other = Signer()
        assertEquals(Verdict.Refused(Why.OTHER_KEY), judge(signed = other.sign(info().copy(macID = other.macID))))
        assertEquals(Verdict.Refused(Why.NOT_NEWER), judge(signed = m.sign(info(issuedAt = 70.0))))
        assertEquals(Verdict.Refused(Why.NOT_NEWER), judge(signed = m.sign(info(issuedAt = 69.0))))
        assertEquals(Verdict.Refused(Why.OTHER_MAC), judge(mac = saved.copy(macID = "0000000000000000")))
    }

    @Test fun theSessionsOwnKeyMustHaveSignedIt() =
        // The record and the pin are this Mac's, but the session's handshake saw another key.
        assertEquals(Verdict.Refused(Why.OTHER_KEY), judge(sessionFp = Signer().fingerprint))

    @Test fun anEmptyListOrRemoteAccessOffKeepsTheSavedAddresses() {
        val empty = saved.applying(judge(signed = m.sign(info(addresses = emptyList()))) as Verdict.Accepted)
        assertEquals(listOf("100.64.0.1"), empty.addresses.map { it.host })
        assertEquals(71.0, empty.issuedAt!!, 0.0)
        val off = saved.applying(judge(signed = m.sign(info(remoteAccess = false))) as Verdict.Accepted)
        assertEquals(listOf("100.64.0.1"), off.addresses.map { it.host })
        val nothingKeepable = saved.applying(judge(signed = m.sign(info(addresses = listOf(a("fe80::9", "lan", "Wi-Fi"))))) as Verdict.Accepted)
        assertEquals(listOf("100.64.0.1"), nothingKeepable.addresses.map { it.host })
    }

    @Test fun aKind18ThatNamesNoFormKeepsTheOneTaken() =
        assertEquals("laptop", saved.copy(form = "laptop").applying(judge(signed = m.sign(info(form = null))) as Verdict.Accepted).form)

    @Test fun anEmptyNameAndABadPortKeepWhatWasSaved() {
        val next = saved.applying(judge(signed = m.sign(info(name = "\u0000", port = 0))) as Verdict.Accepted)
        assertEquals("Studio", next.name)
        assertEquals(7455, next.remotePort)
    }

    @Test fun atMostSixteenAddresses() {
        val many = (1..40).map { a("100.64.0.$it") }
        assertEquals(SavedAddresses.MAX, (judge(signed = m.sign(info(addresses = many))) as Verdict.Accepted).addresses.size)
    }

    @Test fun keepableAsSwift() {
        for (host in listOf("fe8-mac.tail1.ts.net", "fe9-mac.local", "fearless.example.net", "february.example.net", "169.254.example.net", "127.example.net",
            "fe7f::1", "fec0::1", "fe8::1", "fe9::1", "0fe8::1", "8.8.8.8", "100.64.0.9", "2001:db8::1")) assertTrue(host, SavedAddresses.keepable(host, allowLoopback = false))
        for (host in listOf("FE80::1", "fe90::1", "fea0::1", "febf::1", "::ffff:169.254.3.4", "0:0:0:0:0:0:0:1", "::ffff:127.0.0.1", "localhost.",
            "localhost", "foo.localhost", "0.0.0.0", "0.1.2.3", "255.255.255.255", "224.0.0.1", "239.1.2.3", "::", "ff02::1", "ff00::", "fe80::1%en0", "not an address", "100.64.0.9:7455")) assertFalse(host, SavedAddresses.keepable(host, allowLoopback = false))
        assertTrue(SavedAddresses.keepable("::ffff:127.0.0.1", allowLoopback = true))
        assertTrue(SavedAddresses.keepable("0:0:0:0:0:0:0:1", allowLoopback = true))
    }

    @Test fun aRecordFromBeforeFormDecodes() {
        val old = """{"v":1,"macs":[{"macID":"M","fingerprint":"","name":"Studio","recognitionKey":"","pairedAt":1}]}"""
        val dir = kotlin.io.path.createTempDirectory().toFile()
        java.io.File(dir, "saved-macs.json").writeText(old)
        assertEquals(null, io.github.cuongnq93.vyu.protocol.saved.SavedMacsFile(dir).load().macs.single().form)
        dir.deleteRecursively()
    }

    @Test fun portsAndFreeTextAreBounded() {
        val addrs = listOf(MacAddress("100.64.0.5", 0, "vpn", "x"), MacAddress("100.64.0.6", 70000, "vpn", "x"), MacAddress("100.64.0.7", 7455, "vpn", "T\u0000" + "a".repeat(500)))
        val v = judge(signed = m.sign(info(addresses = addrs, form = "toaster"))) as Verdict.Accepted
        assertEquals(listOf("100.64.0.7"), v.addresses.map { it.host })
        val next = saved.applying(v)
        assertEquals("desktop", next.form)
        assertTrue(next.addresses.single().via.length < 100)
        assertFalse(next.addresses.single().via.contains('\u0000'))
        assertEquals("pro", saved.applying(judge(signed = m.sign(info(form = "pro"))) as Verdict.Accepted).form)
    }

    @Test fun aNonFiniteIssuedAtIsRefused() {
        val json = """{"v":1,"macID":"${m.macID}","name":"Studio","issuedAt":1e999,"remoteAccess":true,"remotePort":7455,"internet":false,"addresses":[]}""".toByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(m.pair.private); update(json); sign() }
        val b = Base64.getEncoder()
        assertTrue(judge(signed = SignedMacInfo(b.encodeToString(json), b.encodeToString(m.point), b.encodeToString(sig))) is Verdict.Refused)
    }

    @Test fun aRecordWithNoIssuedAtTakesOnlyAPositiveOne() {
        val fresh = saved.copy(issuedAt = null)
        assertEquals(Verdict.Refused(Why.NOT_NEWER), judge(signed = m.sign(info(issuedAt = 0.0)), mac = fresh))
        assertTrue(judge(signed = m.sign(info(issuedAt = 0.5)), mac = fresh) is Verdict.Accepted)
    }
}
