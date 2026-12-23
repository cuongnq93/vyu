package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.Spki
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.tls.SoftwareCredentials
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.security.KeyPairGenerator
import java.security.cert.CertificateException
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TlsTest {
    private val device = SoftwareCredentials.generate()

    @Test fun ourCertificateCarriesOurKeyAndIsSelfSigned() {
        val cert = device.certificate
        assertArrayEquals(device.fingerprint, Spki.fingerprint(cert.publicKey))
        assertEquals("SHA256withECDSA", cert.sigAlgName)
        assertEquals(3, cert.version)
        cert.verify(cert.publicKey)
    }

    @Test fun aPinnedSessionNegotiatesVyu1AndCarriesMessages() {
        TestMacServer().use { mac ->
            val t = mac.acceptOnce { s ->
                val ping = MessageReader(s.inputStream).next()!!
                s.outputStream.write(StreamMessage.serialize(Kind.PONG, ping.payload))
                s.outputStream.flush()
            }
            VyuTls.connect("127.0.0.1", mac.port, VyuTls.SESSION_ALPN, device, pin = mac.credentials.fingerprint).use { c ->
                assertEquals("sill/1", c.alpn)
                assertArrayEquals(mac.credentials.fingerprint, c.peerFingerprint)
                c.output.write(StreamMessage.serialize(Kind.PING, byteArrayOf(1, 2, 3)))
                c.output.flush()
                val pong = MessageReader(c.input).next()!!
                assertEquals(Kind.PONG, pong.header.kind)
                assertArrayEquals(byteArrayOf(1, 2, 3), pong.payload)
            }
            t.join(5000)
            assertNull(mac.failure)
            assertArrayEquals("the Mac saw this device's key", device.fingerprint, mac.lastClientFingerprint)
        }
    }

    @Test fun thePairingProtocolIsNegotiatedToo() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            VyuTls.connect("127.0.0.1", mac.port, VyuTls.PAIRING_ALPN, device, pin = null).use { c ->
                assertEquals("sill-pair/1", c.alpn)
            }
        }
    }

    @Test fun withoutAPinAnyP256KeyIsTakenAndReported() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            VyuTls.connect("127.0.0.1", mac.port, VyuTls.PAIRING_ALPN, device, pin = null).use { c ->
                assertArrayEquals(mac.credentials.fingerprint, c.peerFingerprint)
            }
        }
    }

    @Test fun aWrongPinIsRefusedAndNamesTheKeyThatAnswered() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            val other = SoftwareCredentials.generate().fingerprint
            val e = assertThrows(PinMismatchException::class.java) {
                VyuTls.connect("127.0.0.1", mac.port, VyuTls.SESSION_ALPN, device, pin = other)
            }
            assertArrayEquals(mac.credentials.fingerprint, e.seen)
        }
    }

    @Test fun aSuccessorKeyMayAnswerInThePinsPlace() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            val old = SoftwareCredentials.generate().fingerprint
            VyuTls.connect("127.0.0.1", mac.port, VyuTls.SESSION_ALPN, device, pin = old, alsoAccept = listOf(mac.credentials.fingerprint)).use { c ->
                assertArrayEquals(mac.credentials.fingerprint, c.peerFingerprint)
            }
        }
    }

    @Test fun aMacThatRefusesOurKeyIsReportedAsSuch() {
        TestMacServer(refuseClients = true).use { mac ->
            mac.acceptOnce { s -> MessageReader(s.inputStream).next() }
            val error = runCatching {
                VyuTls.connect("127.0.0.1", mac.port, VyuTls.SESSION_ALPN, device, pin = mac.credentials.fingerprint).use { c ->
                    c.output.write(StreamMessage.serialize(Kind.HELLO, "{}".toByteArray()))
                    c.output.flush()
                    MessageReader(c.input).next()
                }
            }.exceptionOrNull()
            assertNotNull("the session cannot go on", error)
            assertTrue("$error", VyuTls.peerRefusedOurKey(error!!))
            assertTrue("not a pin failure: $error", generateSequence(error) { it.cause }.none { it is PinMismatchException })
        }
    }

    @Test fun twoConnectsAreTwoFullHandshakes() {
        TestMacServer().use { mac ->
            repeat(2) {
                val t = mac.acceptOnce { }
                VyuTls.connect("127.0.0.1", mac.port, VyuTls.SESSION_ALPN, device, pin = null).close()
                t.join(5000)
            }
            assertEquals(2, mac.sessions.size)
            val (a, b) = mac.sessions
            assertTrue("no resumption", !a.id.contentEquals(b.id) || a.creationTime != b.creationTime)
            assertTrue("different session ids", !a.id.contentEquals(b.id))
        }
    }

    @Test fun aMacOfferingAnotherProtocolIsRefused() {
        TestMacServer(alpns = emptyArray()).use { mac ->
            mac.acceptOnce { }
            val e = runCatching { VyuTls.connect("127.0.0.1", mac.port, VyuTls.SESSION_ALPN, device, pin = null) }.exceptionOrNull()
            assertNotNull(e)
            assertTrue("$e", e is IOException)
        }
    }

    @Test fun aCancelDuringAConnectEndsItPromptly() {
        java.net.ServerSocket(0, 8, java.net.InetAddress.getLoopbackAddress()).use { silent ->
            val dial = VyuTls.Dial()
            thread { Thread.sleep(300); dial.cancel() }
            val start = System.nanoTime()
            assertThrows(IOException::class.java) {
                dial.connect(InetSocketAddress("127.0.0.1", silent.localPort), VyuTls.SESSION_ALPN, device, null, 10_000)
            }
            assertTrue("took ${(System.nanoTime() - start) / 1_000_000} ms", System.nanoTime() - start < 2_000_000_000L)
        }
    }

    @Test fun aCancelBeforeAConnectThrowsAtOnce() {
        val dial = VyuTls.Dial()
        dial.cancel()
        val start = System.nanoTime()
        assertThrows(IOException::class.java) {
            dial.connect(InetSocketAddress("127.0.0.1", 9), VyuTls.SESSION_ALPN, device, null, 10_000)
        }
        assertTrue(System.nanoTime() - start < 500_000_000L)
    }

    @Test fun anAbortReturnsAtOnceAndEndsABlockedRead() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s -> Thread.sleep(3000); s.close() }
            val c = VyuTls.connect("127.0.0.1", mac.port, VyuTls.SESSION_ALPN, device, pin = null)
            val read = AtomicReference<Throwable?>(null)
            val reader = thread { try { c.input.read(); read.set(IOException("read returned")) } catch (e: Throwable) { read.set(e) } }
            Thread.sleep(200)
            val start = System.nanoTime()
            c.abort()
            assertTrue(System.nanoTime() - start < 500_000_000L)
            reader.join(2000)
            assertTrue("the read ended", !reader.isAlive)
            assertTrue("${read.get()}", read.get() is IOException && read.get()?.message != "read returned")
        }
    }

    @Test fun thePinnedTrustManagerRefusesP384AndRsaKeys() {
        val trust = io.github.cuongnq93.vyu.protocol.tls.PinnedTrustManager(null)
        val p384 = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp384r1")) }.generateKeyPair()
        val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val certs = listOf(
            TestCerts.selfSigned(p384, "SHA384withECDSA", byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x04, 0x03, 0x03), nullParams = false),
            TestCerts.selfSigned(rsa, "SHA256withRSA", byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x0b), nullParams = true),
        )
        for (cert in certs) {
            assertThrows(CertificateException::class.java) { trust.checkServerTrusted(arrayOf(cert), "ECDHE") }
        }
    }

    @Test fun aKeyIsKeptAcrossRuns() {
        val dir = Files.createTempDirectory("vyu-key").toFile()
        try {
            val first = SoftwareCredentials.loadOrCreate(dir)
            val second = SoftwareCredentials.loadOrCreate(dir)
            assertArrayEquals(first.fingerprint, second.fingerprint)
            assertTrue(File(dir, "device-key.pk8").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
