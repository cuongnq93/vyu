package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.client.PairingClient
import io.github.cuongnq93.vyu.protocol.model.PairRequest
import io.github.cuongnq93.vyu.protocol.model.PairResult
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.pairing.PairingProof
import io.github.cuongnq93.vyu.protocol.pairing.PasswordPairing
import io.github.cuongnq93.vyu.protocol.pairing.Spki
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.SoftwareCredentials
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordClientTest {
    private val device = SoftwareCredentials.generate()
    private val client = PairingClient(device, "Test Fold", "SM-TEST")
    private val recognitionKey = Random.nextBytes(32)

    private fun TestMacServer.answerOnce(seen: AtomicReference<PairRequest>, answer: (PairRequest, ByteArray, ByteArray) -> PairResult) =
        acceptOnce { s: SSLSocket ->
            val m = MessageReader(s.inputStream).next()!!
            assertEquals(Kind.PAIR_REQUEST, m.header.kind)
            val request = WireJson.decode<PairRequest>(m.payload)!!
            seen.set(request)
            val deviceFp = Spki.fingerprint(s.session.peerCertificates[0].publicKey)!!
            s.outputStream.write(StreamMessage.serialize(Kind.PAIR_RESULT, WireJson.encode(answer(request, credentials.fingerprint, deviceFp))))
            s.outputStream.flush()
        }

    private fun ok(key: ByteArray, macFp: ByteArray, deviceFp: ByteArray, method: String, access: String? = null) = PairResult(
        ok = true, proof = Base64Url.encode(PairingProof.macProof(key, macFp, deviceFp, PairingProof.generationFor(method))),
        macID = MacId.make(macFp), name = "Mac mini", recognitionKey = Base64Url.encode(recognitionKey), access = access,
    )

    private fun at(mac: TestMacServer) = InetSocketAddress("127.0.0.1", mac.port)

    @Test fun theProbeSeesTheMacsKeyAndSendsNothing() {
        TestMacServer().use { mac ->
            val got = AtomicReference<Int>()
            // The device closes as soon as its handshake is done: no byte, then the end (or a reset).
            mac.acceptOnce { s -> got.set(try { s.inputStream.read() } catch (e: java.io.IOException) { -1 }) }
            assertArrayEquals(mac.credentials.fingerprint, client.probeKey(at(mac)))
            Thread.sleep(200)
            assertEquals(-1, got.get()) // the device closed without a byte
        }
    }

    @Test fun anUnattendedPasswordSendsVersion2AndPairs() {
        TestMacServer().use { mac ->
            val seen = AtomicReference<PairRequest>()
            mac.answerOnce(seen) { r, macFp, devFp ->
                val k = PasswordPairing.key(PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()), macFp)!!
                ok(k, macFp, devFp, r.method)
            }
            val typed = PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray())
            val answer = client.pairWithPassword(at(mac), mac.credentials.fingerprint, typed) as PairingClient.Answer.Paired
            assertEquals(MacId.make(mac.credentials.fingerprint), answer.macID)
            assertEquals(2, seen.get().v)
            assertEquals(PairRequest.PASSWORD, seen.get().method)
            assertTrue((typed as PasswordPairing.Typed.Password).chars.all { it == '\u0000' })
        }
    }

    @Test fun aOneTimePasswordAnsweredAsAGuestIsAGuest() {
        TestMacServer().use { mac ->
            val seen = AtomicReference<PairRequest>()
            mac.answerOnce(seen) { r, macFp, devFp ->
                ok(PasswordPairing.key(PasswordPairing.classify("K7M2X9PQ".toCharArray()), macFp)!!, macFp, devFp, r.method, PairResult.GUEST)
            }
            val answer = client.pairWithPassword(at(mac), mac.credentials.fingerprint, PasswordPairing.classify("k7m2-x9pq".toCharArray()))
            assertTrue(answer is PairingClient.Answer.Guest)
            answer as PairingClient.Answer.Guest
            assertEquals(MacId.make(mac.credentials.fingerprint), answer.macID)
            assertArrayEquals(recognitionKey, answer.recognitionKey)
            assertEquals(PairRequest.ONE_TIME, seen.get().method)
        }
    }

    @Test fun aGuestAnswerToTheUnattendedPasswordIsInvalid() {
        TestMacServer().use { mac ->
            mac.answerOnce(AtomicReference()) { r, macFp, devFp ->
                ok(PasswordPairing.key(PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()), macFp)!!, macFp, devFp, r.method, PairResult.GUEST)
            }
            assertTrue(client.pairWithPassword(at(mac), mac.credentials.fingerprint, PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()))
                is PairingClient.Answer.Invalid)
        }
    }

    @Test fun aFirstGenerationProofNeverPassesForAPassword() {
        TestMacServer().use { mac ->
            mac.answerOnce(AtomicReference()) { _, macFp, devFp ->
                val k = PasswordPairing.key(PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()), macFp)!!
                ok(k, macFp, devFp, PairRequest.CODE) // proof_M under sill-pair-v1
            }
            assertTrue(client.pairWithPassword(at(mac), mac.credentials.fingerprint, PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()))
                is PairingClient.Answer.Invalid)
        }
    }

    @Test fun aRefusalCarriesTriesLeftRetryAfterAndTheMacsWords() {
        TestMacServer().use { mac ->
            mac.answerOnce(AtomicReference()) { _, _, _ -> PairResult(ok = false, reason = PairResult.PAUSED, retryAfter = 300.0, message = "Paused.") }
            val r = client.pairWithPassword(at(mac), mac.credentials.fingerprint, PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()))
                as PairingClient.Answer.Refused
            assertEquals(PairResult.PAUSED, r.reason)
            assertEquals(300.0, r.retryAfter!!, 0.0)
            assertEquals("Paused.", r.message)
        }
    }

    @Test fun aPasswordNeverGoesToAKeyOtherThanThePin() {
        TestMacServer().use { mac ->
            mac.acceptOnce { }
            val other = SoftwareCredentials.generate().fingerprint
            assertThrows(PinMismatchException::class.java) {
                client.pairWithPassword(at(mac), other, PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()))
            }
        }
    }

    @Test fun nothingTypedSendsNothing() {
        TestMacServer().use { mac ->
            assertThrows(IllegalArgumentException::class.java) {
                client.pairWithPassword(at(mac), mac.credentials.fingerprint, PasswordPairing.Typed.Empty)
            }
        }
    }

    @Test fun aGuestAnswerToTheTwelveDigitCodeIsInvalid() {
        TestMacServer().use { mac ->
            mac.answerOnce(AtomicReference()) { r, macFp, devFp ->
                ok(io.github.cuongnq93.vyu.protocol.pairing.PairingProof.codeKey("123456789012", macFp)!!, macFp, devFp, r.method, PairResult.GUEST)
            }
            assertTrue(client.pairWithCode(at(mac), mac.credentials.fingerprint, "123456789012") is PairingClient.Answer.Invalid)
        }
    }

    @Test fun aProofFromAnotherPasswordsKIsInvalid() {
        TestMacServer().use { mac ->
            mac.answerOnce(AtomicReference()) { r, macFp, devFp ->
                ok(PasswordPairing.key(PasswordPairing.classify("Some-Other-Pass-9x".toCharArray()), macFp)!!, macFp, devFp, r.method)
            }
            assertTrue(client.pairWithPassword(at(mac), mac.credentials.fingerprint, PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()))
                is PairingClient.Answer.Invalid)
        }
    }
}
