package io.github.cuongnq93.vyu.protocol.pairing

import io.github.cuongnq93.vyu.protocol.Outcome
import java.io.ByteArrayOutputStream

/**
 * The QR code's content, also a link another app can hand over (always behind a confirmation):
 * `vyu://pair?v=1&m=<macID>&k=<fp>&s=<secret>&n=<name>&p=<port>&a=<address>…` (Pairing.swift's PairLink).
 */
class PairLink private constructor(
    val macID: String,
    val fingerprint: ByteArray,
    val secret: ByteArray,
    val name: String,
    val port: Int,
    val addresses: List<ParsedAddress>,
) {
    sealed interface Failure {
        data object NotALink : Failure
        data object Version : Failure
        data class Field(val key: String) : Failure
        data object MacIdMismatch : Failure
        data class Address(val raw: String) : Failure
    }

    /** The link as the QR code carries it, values percent-encoded down to RFC 3986's unreserved characters and ":". */
    val url: String
        get() {
            val items = mutableListOf(
                "v" to "1", "m" to macID, "k" to Base64Url.encode(fingerprint), "s" to Base64Url.encode(secret),
                "n" to name, "p" to port.toString(),
            )
            addresses.take(MAX_ADDRESSES).forEach { items += "a" to it.text }
            return "vyu://pair?" + items.joinToString("&") { "${it.first}=${escape(it.second)}" }
        }

    override fun toString(): String = "PairLink($macID, $name, port $port, ${addresses.map { it.text }})"

    companion object {
        const val MAX_ADDRESSES = 5
        const val NAME_LIMIT = 64
        private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~:"

        fun create(fingerprint: ByteArray, secret: ByteArray, name: String, port: Int, addresses: List<ParsedAddress>): PairLink {
            val clean = SafeText.label(name, NAME_LIMIT)
            return PairLink(MacId.make(fingerprint), fingerprint, secret, clean.ifEmpty { "Mac" }, port, addresses.take(MAX_ADDRESSES))
        }

        /**
         * Refuses v ≠ 1; a missing, repeated or malformed m, k, s or p; m ≠ MacID(k); any a the
         * address parser refuses. Ignores unknown parameters, keeps the first 5 addresses, cleans n.
         * Read as Foundation's URLComponents reads it: user, port and fragment ignored, a path of
         * "" or "/", "%" escapes decoded (an invalid one kept as it is), "+" kept.
         */
        fun parse(text: String): Outcome<PairLink, Failure> {
            val t = text.trim { SafeText.isWhitespace(it.code) }.substringBefore('#')
            val colon = t.indexOf(':')
            if (colon <= 0 || !t.substring(0, colon).equals("vyu", ignoreCase = true)) return Outcome.Err(Failure.NotALink)
            val rest = t.substring(colon + 1)
            if (!rest.startsWith("//")) return Outcome.Err(Failure.NotALink)
            val afterSlashes = rest.substring(2)
            val authorityEnd = afterSlashes.indexOfFirst { it == '/' || it == '?' }.let { if (it < 0) afterSlashes.length else it }
            val host = afterSlashes.substring(0, authorityEnd).substringAfterLast('@').substringBefore(':')
            if (!host.equals("pair", ignoreCase = true)) return Outcome.Err(Failure.NotALink)
            val tail = afterSlashes.substring(authorityEnd)
            val question = tail.indexOf('?')
            val path = if (question < 0) tail else tail.substring(0, question)
            if (path != "" && path != "/") return Outcome.Err(Failure.NotALink)
            if (question < 0) return Outcome.Err(Failure.NotALink)
            val query = tail.substring(question + 1)
            val items: List<Pair<String, String?>> = if (query.isEmpty()) emptyList() else query.split('&').map { part ->
                val eq = part.indexOf('=')
                if (eq < 0) percentDecode(part) to null else percentDecode(part.substring(0, eq)) to percentDecode(part.substring(eq + 1))
            }
            fun single(key: String): String? {
                val values = items.filter { it.first == key }
                if (values.size != 1) return null
                return values[0].second?.takeIf { it.isNotEmpty() }
            }
            val v = single("v") ?: return Outcome.Err(Failure.Version)
            if (v != "1") return Outcome.Err(Failure.Version)
            val m = single("m")?.takeIf(MacId::isWellFormed) ?: return Outcome.Err(Failure.Field("m"))
            val fp = single("k")?.let(Base64Url::decode)?.takeIf { it.size == 32 } ?: return Outcome.Err(Failure.Field("k"))
            val secret = single("s")?.let(Base64Url::decode)?.takeIf { it.size == 16 } ?: return Outcome.Err(Failure.Field("s"))
            val port = single("p")?.takeIf { p -> p.length <= 5 && p.all { it in '0'..'9' } }?.toInt()?.takeIf { it in 1..65535 }
                ?: return Outcome.Err(Failure.Field("p"))
            if (m != MacId.make(fp)) return Outcome.Err(Failure.MacIdMismatch)
            val addresses = mutableListOf<ParsedAddress>()
            for ((key, value) in items) {
                if (key != "a") continue
                val parsed = value?.let(AddressParser::parse)
                if (parsed !is Outcome.Ok) return Outcome.Err(Failure.Address(value ?: ""))
                addresses += parsed.value
            }
            val name = items.firstOrNull { it.first == "n" }?.second ?: ""
            return Outcome.Ok(create(fp, secret, name, port, addresses))
        }

        private fun escape(s: String): String {
            val out = StringBuilder()
            for (b in s.toByteArray(Charsets.UTF_8)) {
                val c = (b.toInt() and 0xFF).toChar()
                if (b >= 0 && c in UNRESERVED) out.append(c) else out.append('%').append("%02X".format(b.toInt() and 0xFF))
            }
            return out.toString()
        }

        private fun percentDecode(s: String): String {
            val out = ByteArrayOutputStream()
            var i = 0
            while (i < s.length) {
                if (s[i] == '%' && i + 2 < s.length && isHex(s[i + 1]) && isHex(s[i + 2])) {
                    out.write(s.substring(i + 1, i + 3).toInt(16))
                    i += 3
                    continue
                }
                // An invalid escape stays as it is, as URLComponents leaves "%ZZ".
                val cp = s.codePointAt(i)
                val bytes = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8)
                out.write(bytes, 0, bytes.size)
                i += Character.charCount(cp)
            }
            return out.toString("UTF-8")
        }

        private fun isHex(c: Char): Boolean = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
    }
}
