package io.github.cuongnq93.vyu.protocol

import org.junit.Assert.assertSame
import kotlin.concurrent.thread
import java.net.InetSocketAddress
import java.io.IOException
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.client.PairingClient
import io.github.cuongnq93.vyu.protocol.client.SessionConnection
import io.github.cuongnq93.vyu.protocol.model.Hello
import io.github.cuongnq93.vyu.protocol.model.PairRequest
import io.github.cuongnq93.vyu.protocol.model.PairResult
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.WindowList
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.pairing.PairingCode
import io.github.cuongnq93.vyu.protocol.pairing.PairingProof
import io.github.cuongnq93.vyu.protocol.pairing.Spki
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.SoftwareCredentials
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientTest {
    private val device = SoftwareCredentials.generate()
    private val client = PairingClient(device, "Test Fold", "SM-TEST")
    private val recognitionKey = Random.nextBytes(32)

    /** A code whose check digit is right. */
    private val code: String = run {
        val digits = List(11) { Random.nextInt(10) }
        (digits + PairingCode.checkDigit(digits)).joinToString("")
    }

    /** The Mac's side of one pairing connection: reads kind 19, answers with [answer]. */
    private fun TestMacServer.answerOnce(seen: AtomicReference<PairRequest>? = null, answer: (PairRequest, ByteArray, ByteArray) -> PairResult) =
        acceptOnce { s: SSLSocket ->
            assertEquals("sill-pair/1", s.applicationProtocol)
            val m = MessageReader(s.inputStream).next()!!
            assertEquals(Kind.PAIR_REQUEST, m.header.kind)
            assertTrue(m.payload.size <= StreamMessage.MAX_PAIRING_PAYLOAD)
            val request = WireJson.decode<PairRequest>(m.payload)!!
            seen?.set(request)
            val deviceFp = Spki.fingerprint(s.session.peerCertificates[0].publicKey)!!
            s.outputStream.write(StreamMessage.serialize(Kind.PAIR_RESULT, WireJson.encode(answer(request, credentials.fingerprint, deviceFp))))
            s.outputStream.flush()
        }

    private fun TestMacServer.okFor(key: ByteArray, macFp: ByteArray, deviceFp: ByteArray) = PairResult(
        ok = true, proof = Base64Url.encode(PairingProof.macProof(key, macFp, deviceFp)), macID = MacId.make(macFp),
        name = "Mac\nmini", recognitionKey = Base64Url.encode(recognitionKey),
    )

    @Test fun anAskIsOneRequestAndComesBackWithTheKeyThatAnswered() {
        TestMacServer().use { mac ->
            val seen = AtomicReference<PairRequest>()
            mac.answerOnce(seen) { _, _, _ -> PairResult(ok = false, reason = PairResult.SHOWN) }
            val answer = client.ask("127.0.0.1", mac.port)
            assertTrue(answer is PairingClient.Answer.Refused)
            assertEquals(PairResult.SHOWN, (answer as PairingClient.Answer.Refused).reason)
            assertArrayEquals(mac.credentials.fingerprint, answer.macFingerprint)
            assertEquals(PairRequest(method = "ask", proof = "", name = "Test Fold", model = "SM-TEST"), seen.get())
        }
    }

    @Test fun aCodePairingSendsTheDeviceProofAndChecksTheMacs() {
        TestMacServer().use { mac ->
            val seen = AtomicReference<PairRequest>()
            mac.answerOnce(seen) { _, macFp, deviceFp -> mac.okFor(PairingProof.codeKey(code, macFp)!!, macFp, deviceFp) }
            val answer = client.pairWithCode("127.0.0.1", mac.port, mac.credentials.fingerprint, code) as PairingClient.Answer.Paired
            assertEquals(MacId.make(mac.credentials.fingerprint), answer.macID)
            assertEquals("Mac mini", answer.name)
            assertArrayEquals(recognitionKey, answer.recognitionKey)
            val key = PairingProof.codeKey(code, mac.credentials.fingerprint)!!
            assertEquals(Base64Url.encode(PairingProof.deviceProof(key, device.fingerprint, mac.credentials.fingerprint)), seen.get().proof)
            assertEquals("code", seen.get().method)
        }
    }

    @Test fun aTypedPairingWithoutAPinDerivesTheKeyFromTheKeyThatAnswered() {
        TestMacServer().use { mac ->
            mac.answerOnce { _, macFp, deviceFp -> mac.okFor(PairingProof.codeKey(code, macFp)!!, macFp, deviceFp) }
            assertTrue(client.pairWithCode("127.0.0.1", mac.port, null, code) is PairingClient.Answer.Paired)
        }
    }

    @Test fun aMalformedCodeThrowsBeforeAnyConnection() {
        TestMacServer().use { mac ->
            val t = mac.acceptOnce { }
            for (bad in listOf("", "12345", "1234567890123", "12345678901a", "１２３４５６７８９０１２")) {
                assertThrows(IllegalArgumentException::class.java) { client.pairWithCode("127.0.0.1", mac.port, mac.credentials.fingerprint, bad) }
                assertThrows(IllegalArgumentException::class.java) { client.pairWithCode("127.0.0.1", mac.port, null, bad) }
            }
            t.join(300)
            assertTrue("the Mac never saw a connection", mac.sessions.isEmpty() && mac.lastClientFingerprint == null)
        }
    }

    @Test fun anOkWithNoProofAndNoMethodIsInvalid() {
        TestMacServer().use { mac ->
            mac.answerOnce { _, macFp, _ -> PairResult(ok = true, macID = MacId.make(macFp), name = "Mac", recognitionKey = Base64Url.encode(recognitionKey)) }
            assertTrue(client.pairWithCode("127.0.0.1", mac.port, mac.credentials.fingerprint, code) is PairingClient.Answer.Invalid)
        }
    }

    @Test fun aShortRecognitionKeyIsInvalid() {
        TestMacServer().use { mac ->
            mac.answerOnce { _, macFp, deviceFp ->
                mac.okFor(PairingProof.codeKey(code, macFp)!!, macFp, deviceFp).copy(recognitionKey = Base64Url.encode(Random.nextBytes(31)))
            }
            assertTrue(client.pairWithCode("127.0.0.1", mac.port, mac.credentials.fingerprint, code) is PairingClient.Answer.Invalid)
        }
    }

    @Test fun theDeviceNameIsSentAsASafeLabel() {
        TestMacServer().use { mac ->
            val seen = AtomicReference<PairRequest>()
            mac.answerOnce(seen) { _, _, _ -> PairResult(ok = false, reason = "code") }
            PairingClient(device, "A\nB" + "x".repeat(100), "M\u0007odel").ask("127.0.0.1", mac.port)
            assertEquals("A Bxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx".take(64), seen.get().name)
            assertEquals("Model", seen.get().model)
        }
    }

    @Test fun aQrPairingUsesTheSecret() {
        TestMacServer().use { mac ->
            val secret = Random.nextBytes(16)
            mac.answerOnce { request, macFp, deviceFp ->
                assertEquals("qr", request.method)
                mac.okFor(PairingProof.qrKey(secret), macFp, deviceFp)
            }
            assertTrue(client.pairWithSecret("127.0.0.1", mac.port, mac.credentials.fingerprint, secret) is PairingClient.Answer.Paired)
        }
    }

    @Test fun aWrongMacProofSavesNothing() {
        TestMacServer().use { mac ->
            mac.answerOnce { _, macFp, deviceFp -> mac.okFor(Random.nextBytes(32), macFp, deviceFp) }
            assertTrue(client.pairWithCode("127.0.0.1", mac.port, mac.credentials.fingerprint, code) is PairingClient.Answer.Invalid)
        }
    }

    @Test fun aMacIdThatIsNotItsKeysIsRefused() {
        TestMacServer().use { mac ->
            mac.answerOnce { _, macFp, deviceFp -> mac.okFor(PairingProof.codeKey(code, macFp)!!, macFp, deviceFp).copy(macID = "0000000000000000") }
            assertTrue(client.pairWithCode("127.0.0.1", mac.port, mac.credentials.fingerprint, code) is PairingClient.Answer.Invalid)
        }
    }

    @Test fun aCablePairingThisDeviceNeverAskedForIsRefused() {
        TestMacServer().use { mac ->
            mac.answerOnce { _, macFp, _ -> PairResult(ok = true, macID = MacId.make(macFp), name = "Mac", recognitionKey = Base64Url.encode(recognitionKey), method = PairResult.CABLE) }
            assertTrue(client.ask("127.0.0.1", mac.port) is PairingClient.Answer.Invalid)
        }
    }

    @Test fun aWrongCodeComesBackWithTheTriesLeft() {
        TestMacServer().use { mac ->
            mac.answerOnce { _, _, _ -> PairResult(ok = false, reason = PairResult.CODE, triesLeft = 4) }
            val answer = client.pairWithCode("127.0.0.1", mac.port, mac.credentials.fingerprint, code) as PairingClient.Answer.Refused
            assertEquals(PairResult.CODE, answer.reason)
            assertEquals(4, answer.triesLeft)
        }
    }

    @Test fun aCodeNeverGoesToAKeyOtherThanTheOneAsked() {
        TestMacServer().use { mac ->
            val seen = AtomicReference<PairRequest>()
            mac.answerOnce(seen) { _, _, _ -> PairResult(ok = false, reason = PairResult.CODE) }
            assertThrows(PinMismatchException::class.java) {
                client.pairWithCode("127.0.0.1", mac.port, SoftwareCredentials.generate().fingerprint, code)
            }
            assertNull("the Mac received no request", seen.get())
        }
    }

    @Test fun aSessionSaysHelloFirst() {
        TestMacServer().use { mac ->
            val first = AtomicReference<Kind>()
            mac.acceptOnce { s ->
                val m = MessageReader(s.inputStream).next()!!
                first.set(m.header.kind)
                s.outputStream.write(StreamMessage.serialize(Kind.WINDOW_LIST, WireJson.encode(WindowList("Mac", emptyList(), StreamSource.None))))
                s.outputStream.flush()
            }
            SessionConnection.open("127.0.0.1", mac.port, device, mac.credentials.fingerprint, Hello("0.1.0", "1", 1, "Test Fold")).use { s ->
                val list = s.reader.next()!!
                assertEquals(Kind.WINDOW_LIST, list.header.kind)
                assertEquals("Mac", WireJson.decode<WindowList>(list.payload)!!.macName)
                assertArrayEquals(mac.credentials.fingerprint, s.macFingerprint)
            }
            assertEquals(Kind.HELLO, first.get())
        }
    }

    @Test fun aMessageOverTheDeviceCapIsNeverSent() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s -> MessageReader(s.inputStream).next() }
            SessionConnection.open("127.0.0.1", mac.port, device, mac.credentials.fingerprint, Hello()).use { s ->
                assertThrows(IllegalArgumentException::class.java) { s.send(Kind.INPUT, ByteArray(StreamMessage.MAX_CLIENT_PAYLOAD + 1)) }
            }
        }
    }

    @Test fun aCancelledAskEndsPromptly() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s ->
                MessageReader(s.inputStream).next()
                Thread.sleep(5_000) // reads the ask, never answers
            }
            val dial = VyuTls.Dial()
            thread { Thread.sleep(500); dial.cancel() }
            val started = System.nanoTime()
            assertThrows(IOException::class.java) { client.ask(InetSocketAddress("127.0.0.1", mac.port), null, dial) }
            assertTrue((System.nanoTime() - started) / 1_000_000 < 3_000)
        }
    }

    @Test fun aSessionByAddressReadsFramesIntoOneBuffer() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s ->
                MessageReader(s.inputStream).next()
                s.outputStream.write(StreamMessage.serialize(Kind.FRAME, ByteArray(8) { 7 }) + StreamMessage.serialize(Kind.FRAME, ByteArray(3) { 9 }))
                s.outputStream.flush()
            }
            SessionConnection.open(
                InetSocketAddress("127.0.0.1", mac.port), device, mac.credentials.fingerprint, Hello(), reuseFrameBuffer = true,
            ).use { s ->
                val a = s.reader.next()!!
                assertEquals(8, a.length)
                val b = s.reader.next()!!
                assertEquals(3, b.length)
                assertSame(a.payload, b.payload)
            }
        }
    }

    @Test fun aSessionTakesAnyKeyOfATrustedSetAndSaysWhichAnswered() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s -> MessageReader(s.inputStream).next() }
            val others = List(2) { SoftwareCredentials.generate().fingerprint }
            SessionConnection.open(
                InetSocketAddress("127.0.0.1", mac.port), device, others[0], Hello(), alsoAccept = listOf(others[1], mac.credentials.fingerprint),
            ).use { s -> assertArrayEquals(mac.credentials.fingerprint, s.macFingerprint) }
        }
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            val others = List(2) { SoftwareCredentials.generate().fingerprint }
            val e = assertThrows(PinMismatchException::class.java) {
                SessionConnection.open(InetSocketAddress("127.0.0.1", mac.port), device, others[0], Hello(), alsoAccept = listOf(others[1]))
            }
            assertArrayEquals("a key outside the set is refused, and named", mac.credentials.fingerprint, e.seen)
        }
    }

    @Test fun aSessionWhoseHandshakeDoesNotFinishInTimeEndsItsDial() {
        // Takes the connection (the kernel's backlog) and never says a word of TLS.
        java.net.ServerSocket(0, 8, java.net.InetAddress.getLoopbackAddress()).use { silent ->
            val started = System.nanoTime()
            assertThrows(IOException::class.java) {
                SessionConnection.open(InetSocketAddress("127.0.0.1", silent.localPort), device, null, Hello(), connectTimeoutMs = 300)
            }
            val ms = (System.nanoTime() - started) / 1_000_000
            assertTrue("took $ms ms", ms in 250..2_000)
        }
    }
}
