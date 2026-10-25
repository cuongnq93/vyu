package app.sill.protocol.client

import app.sill.protocol.model.PairRequest
import app.sill.protocol.model.PairResult
import app.sill.protocol.model.WireJson
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.MacId
import app.sill.protocol.pairing.PairingProof
import app.sill.protocol.pairing.SafeText
import app.sill.protocol.tls.DeviceCredentials
import app.sill.protocol.tls.SillTls
import app.sill.protocol.wire.Kind
import app.sill.protocol.wire.MessageReader
import app.sill.protocol.wire.StreamMessage
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/**
 * One device's pairing exchanges with a Mac (docs/home-pairing-plan.md §7.5): each a TLS
 * connection with ALPN sill-pair/1, exactly one kind 19 out and one kind 20 back. Blocking: call
 * it off the main thread. Each takes an optional [SillTls.Dial], so another thread can cancel it.
 */
class PairingClient(private val credentials: DeviceCredentials, private val deviceName: String, private val model: String?) {
    sealed interface Answer {
        /** The Mac's key as this connection saw it: what to pin next. */
        val macFingerprint: ByteArray

        class Paired(override val macFingerprint: ByteArray, val macID: String, val name: String, val recognitionKey: ByteArray) : Answer

        class Refused(
            override val macFingerprint: ByteArray,
            val reason: String?,
            val triesLeft: Int?,
            val retryAfter: Double?,
            /** The Mac's own words, one safe line, for a reason this build does not word itself. */
            val message: String?,
        ) : Answer

        /** The Mac said ok but something did not check: nothing may be saved. */
        class Invalid(override val macFingerprint: ByteArray, val why: String) : Answer
    }

    fun ask(host: String, port: Int, pin: ByteArray? = null): Answer = ask(InetSocketAddress(host, port), pin)

    fun cancel(host: String, port: Int, pin: ByteArray): Answer = cancel(InetSocketAddress(host, port), pin)

    fun pairWithCode(host: String, port: Int, macPin: ByteArray?, code: String): Answer =
        pairWithCode(InetSocketAddress(host, port), macPin, code)

    fun pairWithSecret(host: String, port: Int, macPin: ByteArray, secret: ByteArray): Answer =
        pairWithSecret(InetSocketAddress(host, port), macPin, secret)

    /** "Pair me, now if you can, else show me your code." [pin]: a revoked Mac's saved key; null takes any P-256 key. */
    fun ask(address: InetSocketAddress, pin: ByteArray? = null, dial: SillTls.Dial = SillTls.Dial()): Answer =
        exchange(address, pin, PairRequest.ASK, dial) { null }

    /** The device no longer needs the code its ask put up. */
    fun cancel(address: InetSocketAddress, pin: ByteArray, dial: SillTls.Dial = SillTls.Dial()): Answer =
        exchange(address, pin, PairRequest.CANCEL, dial) { null }

    /**
     * The typed path. [macPin]: the key the ask saw (null from afar, where the key that answers is the
     * one bound). The code is checked before any connection; with a pin the key is derived before
     * connecting, since PBKDF2 inside the open connection would run against the host's 10 s admission.
     */
    fun pairWithCode(address: InetSocketAddress, macPin: ByteArray?, code: String, dial: SillTls.Dial = SillTls.Dial()): Answer {
        require(code.length == 12 && code.all { it in '0'..'9' }) { "a code is 12 digits" }
        val early = macPin?.let { PairingProof.codeKey(code, it) ?: throw IllegalArgumentException("a code is 12 digits") }
        return exchange(address, macPin, PairRequest.CODE, dial) { macFp ->
            early ?: PairingProof.codeKey(code, macFp) ?: throw IllegalArgumentException("a code is 12 digits")
        }
    }

    /** The QR path: the link's secret, pinned to the link's key. */
    fun pairWithSecret(address: InetSocketAddress, macPin: ByteArray, secret: ByteArray, dial: SillTls.Dial = SillTls.Dial()): Answer =
        exchange(address, macPin, PairRequest.QR, dial) { PairingProof.qrKey(secret) }

    private fun exchange(address: InetSocketAddress, pin: ByteArray?, method: String, dial: SillTls.Dial, keyFor: (ByteArray) -> ByteArray?): Answer {
        dial.connect(address, SillTls.PAIRING_ALPN, credentials, pin).use { c ->
            c.socket.soTimeout = REPLY_DEADLINE_MS
            val macFp = c.peerFingerprint
            val key = keyFor(macFp)
            val proof = key?.let { Base64Url.encode(PairingProof.deviceProof(it, credentials.fingerprint, macFp)) } ?: ""
            val request = WireJson.encode(PairRequest(method = method, proof = proof, name = SafeText.label(deviceName), model = model?.let { SafeText.label(it) }))
            require(request.size <= StreamMessage.MAX_PAIRING_PAYLOAD) { "the pairing request is too large" }
            c.output.write(StreamMessage.serialize(Kind.PAIR_REQUEST, request))
            c.output.flush()
            val reader = MessageReader(c.input)
            val deadline = System.nanoTime() + REPLY_DEADLINE_MS * 1_000_000L
            while (true) {
                val left = (deadline - System.nanoTime()) / 1_000_000L
                if (left <= 0) throw SocketTimeoutException("the Mac did not answer in time")
                c.socket.soTimeout = left.toInt()
                val m = reader.next() ?: throw EOFException("the Mac closed the pairing connection without an answer")
                if (m.header.kind != Kind.PAIR_RESULT) continue
                val result = WireJson.decode<PairResult>(m.payload) ?: return Answer.Invalid(macFp, "the Mac's answer did not decode")
                return judge(result, key, macFp)
            }
        }
    }

    private fun judge(r: PairResult, key: ByteArray?, macFp: ByteArray): Answer {
        if (!r.ok) {
            val message = r.message?.let { SafeText.label(it, 300) }?.takeIf { it.isNotEmpty() }
            return Answer.Refused(macFp, r.reason, r.triesLeft, r.retryAfter, message)
        }
        val macID = r.macID ?: return Answer.Invalid(macFp, "the Mac sent no Mac ID")
        if (macID != MacId.make(macFp)) return Answer.Invalid(macFp, "the Mac ID is not its key's")
        val recognitionKey = r.recognitionKey?.let(Base64Url::decode)?.takeIf { it.size == 32 }
            ?: return Answer.Invalid(macFp, "the Mac sent no recognition key")
        // An Android device never claims the USB cable, so a proof-less ok is never its answer.
        if (r.method == PairResult.CABLE) return Answer.Invalid(macFp, "a cable pairing this device never asked for")
        val proof = r.proof?.let(Base64Url::decode) ?: return Answer.Invalid(macFp, "the Mac sent no proof")
        if (key == null || !PairingProof.isValidMacProof(proof, key, macFp, credentials.fingerprint)) {
            return Answer.Invalid(macFp, "the Mac's proof does not check")
        }
        return Answer.Paired(macFp, macID, SafeText.label(r.name ?: "").ifEmpty { "Mac" }, recognitionKey)
    }

    companion object {
        /** How long a pairing connection waits for kind 20 (pairingReplyDeadline). */
        const val REPLY_DEADLINE_MS = 15_000
    }
}
