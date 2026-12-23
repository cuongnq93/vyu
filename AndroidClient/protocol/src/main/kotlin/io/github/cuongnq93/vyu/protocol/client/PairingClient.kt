package io.github.cuongnq93.vyu.protocol.client

import io.github.cuongnq93.vyu.protocol.model.PairRequest
import io.github.cuongnq93.vyu.protocol.model.PairResult
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.pairing.PairingProof
import io.github.cuongnq93.vyu.protocol.pairing.PasswordPairing
import io.github.cuongnq93.vyu.protocol.pairing.SafeText
import io.github.cuongnq93.vyu.protocol.tls.DeviceCredentials
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/**
 * One device's pairing exchanges with a Mac (docs/home-pairing-plan.md §7.5): each a TLS
 * connection with ALPN sill-pair/1, exactly one kind 19 out and one kind 20 back. Blocking: call
 * it off the main thread. Each takes an optional [VyuTls.Dial], so another thread can cancel it.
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

        /** Let in for one session (`access` "guest", to the one-time password): kept in memory alone, never saved. */
        class Guest(override val macFingerprint: ByteArray, val macID: String, val name: String, val recognitionKey: ByteArray) : Answer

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
    fun ask(address: InetSocketAddress, pin: ByteArray? = null, dial: VyuTls.Dial = VyuTls.Dial()): Answer =
        exchange(address, pin, PairRequest.ASK, dial) { null }

    /** The device no longer needs the code its ask put up. */
    fun cancel(address: InetSocketAddress, pin: ByteArray, dial: VyuTls.Dial = VyuTls.Dial()): Answer =
        exchange(address, pin, PairRequest.CANCEL, dial) { null }

    /**
     * The typed path. [macPin]: the key the ask saw (null from afar, where the key that answers is the
     * one bound). The code is checked before any connection; with a pin the key is derived before
     * connecting, since PBKDF2 inside the open connection would run against the host's 10 s admission.
     */
    fun pairWithCode(address: InetSocketAddress, macPin: ByteArray?, code: String, dial: VyuTls.Dial = VyuTls.Dial()): Answer {
        require(code.length == 12 && code.all { it in '0'..'9' }) { "a code is 12 digits" }
        val early = macPin?.let { PairingProof.codeKey(code, it) ?: throw IllegalArgumentException("a code is 12 digits") }
        return exchange(address, macPin, PairRequest.CODE, dial) { macFp ->
            early ?: PairingProof.codeKey(code, macFp) ?: throw IllegalArgumentException("a code is 12 digits")
        }
    }

    /** The QR path: the link's secret, pinned to the link's key. */
    fun pairWithSecret(address: InetSocketAddress, macPin: ByteArray, secret: ByteArray, dial: VyuTls.Dial = VyuTls.Dial()): Answer =
        exchange(address, macPin, PairRequest.QR, dial) { PairingProof.qrKey(secret) }

    /**
     * The key at [address], for a password typed for a Mac whose key is not known yet: a sill-pair/1
     * connection that takes any P-256 key and closes as soon as its handshake is done, sending nothing.
     * K is then made for that key before the pinned connection that carries kind 19 opens: the Mac
     * waits only 4 s after TLS for it.
     *
     * It trusts whichever key answers first, so a caller may use it only when the password's pin allows
     * any key: a row of an unsaved Mac. For a Mac already saved, pin the saved key instead.
     */
    fun probeKey(address: InetSocketAddress, dial: VyuTls.Dial = VyuTls.Dial()): ByteArray =
        dial.connect(address, VyuTls.PAIRING_ALPN, credentials, null).use { it.peerFingerprint.copyOf() }

    /** The password path with K made for [macPin]; pinned to it. [key] is the caller's to zero. */
    fun pairWithPasswordKey(address: InetSocketAddress, macPin: ByteArray, method: String, key: ByteArray, dial: VyuTls.Dial = VyuTls.Dial()): Answer {
        require(method == PairRequest.PASSWORD || method == PairRequest.ONE_TIME) { "not a password method" }
        return exchange(address, macPin, method, dial) { key }
    }

    /** K, then the pinned exchange; [typed] and K are zeroed whatever happens. Blocking, K included: the CLI's. */
    fun pairWithPassword(address: InetSocketAddress, macPin: ByteArray, typed: PasswordPairing.Typed, dial: VyuTls.Dial = VyuTls.Dial()): Answer {
        val method = typed.method
        val key = try {
            PasswordPairing.key(typed, macPin)
        } finally {
            typed.wipe()
        }
        if (method == null || key == null) throw IllegalArgumentException("nothing typed")
        return try {
            pairWithPasswordKey(address, macPin, method, key, dial)
        } finally {
            key.fill(0)
        }
    }

    private fun exchange(address: InetSocketAddress, pin: ByteArray?, method: String, dial: VyuTls.Dial, keyFor: (ByteArray) -> ByteArray?): Answer {
        dial.connect(address, VyuTls.PAIRING_ALPN, credentials, pin).use { c ->
            c.socket.soTimeout = REPLY_DEADLINE_MS
            val macFp = c.peerFingerprint
            val key = keyFor(macFp)
            val generation = PairingProof.generationFor(method)
            // proof_D lets whoever sees it guess the password offline: zero every copy we own. The base64
            // String copy is immutable and cannot be wiped on the JVM.
            val proof = key?.let {
                val raw = PairingProof.deviceProof(it, credentials.fingerprint, macFp, generation)
                try {
                    Base64Url.encode(raw)
                } finally {
                    raw.fill(0)
                }
            } ?: ""
            val request = WireJson.encode(PairRequest.make(method, proof, SafeText.label(deviceName), model?.let { SafeText.label(it) }))
            var frame: ByteArray? = null
            try {
                require(request.size <= StreamMessage.MAX_PAIRING_PAYLOAD) { "the pairing request is too large" }
                frame = StreamMessage.serialize(Kind.PAIR_REQUEST, request)
                c.output.write(frame)
                c.output.flush()
            } finally {
                request.fill(0)
                frame?.fill(0)
            }
            val reader = MessageReader(c.input)
            val deadline = System.nanoTime() + REPLY_DEADLINE_MS * 1_000_000L
            while (true) {
                val left = (deadline - System.nanoTime()) / 1_000_000L
                if (left <= 0) throw SocketTimeoutException("the Mac did not answer in time")
                c.socket.soTimeout = left.toInt()
                val m = reader.next() ?: throw EOFException("the Mac closed the pairing connection without an answer")
                if (m.header.kind != Kind.PAIR_RESULT) continue
                val result = WireJson.decode<PairResult>(m.payload) ?: return Answer.Invalid(macFp, "the Mac's answer did not decode")
                return judge(result, key, macFp, method)
            }
        }
    }

    private fun judge(r: PairResult, key: ByteArray?, macFp: ByteArray, method: String): Answer {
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
        if (key == null || !PairingProof.isValidMacProof(proof, key, macFp, credentials.fingerprint, PairingProof.generationFor(method))) {
            return Answer.Invalid(macFp, "the Mac's proof does not check")
        }
        val name = SafeText.label(r.name ?: "").ifEmpty { "Mac" }
        if (r.access == PairResult.GUEST) {
            // Only the one-time password lets a guest in; a guest answer to anything else is no pairing at all.
            if (method != PairRequest.ONE_TIME) return Answer.Invalid(macFp, "a guest answer to a request that was not the one-time password")
            return Answer.Guest(macFp, macID, name, recognitionKey)
        }
        return Answer.Paired(macFp, macID, name, recognitionKey)
    }

    companion object {
        /** How long a pairing connection waits for kind 20 (pairingReplyDeadline). */
        const val REPLY_DEADLINE_MS = 15_000
    }
}
