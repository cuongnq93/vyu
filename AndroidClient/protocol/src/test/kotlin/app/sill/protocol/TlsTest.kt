package app.sill.protocol

import app.sill.protocol.pairing.Spki
import app.sill.protocol.tls.PinMismatchException
import app.sill.protocol.tls.SillTls
import app.sill.protocol.tls.SoftwareCredentials
import app.sill.protocol.wire.Kind
import app.sill.protocol.wire.MessageReader
import app.sill.protocol.wire.StreamMessage
import java.io.File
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

    @Test fun aPinnedSessionNegotiatesSill1AndCarriesMessages() {
        TestMacServer().use { mac ->
            val t = mac.acceptOnce { s ->
                val ping = MessageReader(s.inputStream).next()!!
                s.outputStream.write(StreamMessage.serialize(Kind.PONG, ping.payload))
                s.outputStream.flush()
            }
            SillTls.connect("127.0.0.1", mac.port, SillTls.SESSION_ALPN, device, pin = mac.credentials.fingerprint).use { c ->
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
            SillTls.connect("127.0.0.1", mac.port, SillTls.PAIRING_ALPN, device, pin = null).use { c ->
                assertEquals("sill-pair/1", c.alpn)
            }
        }
    }

    @Test fun withoutAPinAnyP256KeyIsTakenAndReported() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            SillTls.connect("127.0.0.1", mac.port, SillTls.PAIRING_ALPN, device, pin = null).use { c ->
                assertArrayEquals(mac.credentials.fingerprint, c.peerFingerprint)
            }
        }
    }

    @Test fun aWrongPinIsRefusedAndNamesTheKeyThatAnswered() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            val other = SoftwareCredentials.generate().fingerprint
            val e = assertThrows(PinMismatchException::class.java) {
                SillTls.connect("127.0.0.1", mac.port, SillTls.SESSION_ALPN, device, pin = other)
            }
            assertArrayEquals(mac.credentials.fingerprint, e.seen)
        }
    }

    @Test fun aSuccessorKeyMayAnswerInThePinsPlace() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            val old = SoftwareCredentials.generate().fingerprint
            SillTls.connect("127.0.0.1", mac.port, SillTls.SESSION_ALPN, device, pin = old, alsoAccept = listOf(mac.credentials.fingerprint)).use { c ->
                assertArrayEquals(mac.credentials.fingerprint, c.peerFingerprint)
            }
        }
    }

    @Test fun aMacThatRefusesOurKeyIsReportedAsSuch() {
        TestMacServer(refuseClients = true).use { mac ->
            mac.acceptOnce { s -> MessageReader(s.inputStream).next() }
            val error = runCatching {
                SillTls.connect("127.0.0.1", mac.port, SillTls.SESSION_ALPN, device, pin = mac.credentials.fingerprint).use { c ->
                    c.output.write(StreamMessage.serialize(Kind.HELLO, "{}".toByteArray()))
                    c.output.flush()
                    MessageReader(c.input).next()
                }
            }.exceptionOrNull()
            assertNotNull("the session cannot go on", error)
            assertTrue("$error", SillTls.peerRefusedOurKey(error!!))
        }
    }

    @Test fun aKeyIsKeptAcrossRuns() {
        val dir = Files.createTempDirectory("sill-key").toFile()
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
