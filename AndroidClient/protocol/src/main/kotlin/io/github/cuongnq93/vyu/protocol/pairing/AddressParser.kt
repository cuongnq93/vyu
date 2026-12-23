package io.github.cuongnq93.vyu.protocol.pairing

import io.github.cuongnq93.vyu.protocol.Outcome

/** One address a person typed, pasted or scanned: a host and an optional port (AddressParser.swift). */
data class ParsedAddress(val host: String, val port: Int?, val kind: Kind) {
    enum class Kind { IPV4, IPV6, NAME }

    /** "host" or "host:port", an IPv6 address in brackets: the form a link's `a` carries. */
    val text: String
        get() {
            val h = if (kind == Kind.IPV6) "[$host]" else host
            return if (port != null) "$h:$port" else h
        }
}

/**
 * The strict parser for every address Vyu takes from a person or a link. Strict because the
 * system is lenient in ways that dial the wrong machine ("1.2.3" as 1.2.0.3). A port of
 * AddressParser.swift, with BSD's inet_aton, inet_pton and inet_ntop written out so the results
 * are macOS's on every platform.
 */
object AddressParser {
    enum class Failure { EMPTY, MALFORMED, ZONE, IPV4, IPV6, NAME, PORT, PAIRING_LINK }

    fun parse(raw: String): Outcome<ParsedAddress, Failure> {
        val s = raw.trim { SafeText.isWhitespace(it.code) }
        if (s.isEmpty()) return Outcome.Err(Failure.EMPTY)
        if (s.lowercase().startsWith("vyu:")) return Outcome.Err(Failure.PAIRING_LINK)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (SafeText.isWhitespace(cp) || cp < 0x20 || cp == 0x7F) return Outcome.Err(Failure.MALFORMED)
            i += Character.charCount(cp)
        }
        if ('%' in s) return Outcome.Err(Failure.ZONE)

        if (s.startsWith("[")) {
            val close = s.indexOf(']')
            if (close < 0) return Outcome.Err(Failure.IPV6)
            val hostPart = s.substring(1, close)
            val rest = s.substring(close + 1)
            var portPart: String? = null
            if (rest.isNotEmpty()) {
                if (rest[0] != ':') return Outcome.Err(Failure.MALFORMED)
                portPart = rest.substring(1)
            }
            val v6 = ipv6(hostPart) ?: return Outcome.Err(Failure.IPV6)
            if (portPart != null) {
                val p = parsePort(portPart) ?: return Outcome.Err(Failure.PORT)
                return Outcome.Ok(v6.copy(port = p))
            }
            return Outcome.Ok(v6)
        }
        val colons = s.count { it == ':' }
        if (colons >= 2) {
            // Two or more colons and no brackets: a bare IPv6 address, never an address plus a port.
            return ipv6(s)?.let { Outcome.Ok(it) } ?: Outcome.Err(Failure.IPV6)
        }
        val hostPart: String
        val portPart: String?
        if (colons == 1) {
            val c = s.indexOf(':')
            hostPart = s.substring(0, c)
            portPart = s.substring(c + 1)
        } else {
            hostPart = s
            portPart = null
        }
        val host = when (val h = hostOnly(hostPart)) {
            is Outcome.Ok -> h.value
            is Outcome.Err -> return h
        }
        if (portPart != null) {
            val p = parsePort(portPart) ?: return Outcome.Err(Failure.PORT)
            return Outcome.Ok(host.copy(port = p))
        }
        return Outcome.Ok(host)
    }

    private fun hostOnly(h: String): Outcome<ParsedAddress, Failure> {
        if (h.isEmpty()) return Outcome.Err(Failure.MALFORMED)
        val labels = (if (h.endsWith(".")) h.dropLast(1) else h).split(".")
        val allNumeric = labels.isNotEmpty() && labels.all { l -> l.isNotEmpty() && l.all { it in '0'..'9' } }
        if (allNumeric) {
            // Only exactly four decimal octets, each 0–255 without a leading zero, and no trailing dot.
            val ok = !h.endsWith(".") && labels.size == 4 &&
                labels.all { (it == "0" || it[0] != '0') && it.length <= 3 && it.toInt() <= 255 }
            return if (ok) Outcome.Ok(ParsedAddress(h, null, ParsedAddress.Kind.IPV4)) else Outcome.Err(Failure.IPV4)
        }
        // Whatever inet_aton would take as an IPv4 address is refused: the system would dial the number, not a name.
        if (acceptedByInetAton(h)) return Outcome.Err(Failure.IPV4)
        if (!isName(h)) return Outcome.Err(Failure.NAME)
        return Outcome.Ok(ParsedAddress(h, null, ParsedAddress.Kind.NAME))
    }

    /** RFC 1123: labels of 1–63 ASCII letters, digits and hyphens, a hyphen at neither end, 253 characters at most. */
    private fun isName(h: String): Boolean {
        val body = if (h.endsWith(".")) h.dropLast(1) else h
        if (body.isEmpty() || body.length > 253) return false
        return body.split(".").all { label ->
            label.length in 1..63 && label.first() != '-' && label.last() != '-' &&
                label.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }
        }
    }

    private fun parsePort(p: String): Int? {
        if (p.isEmpty() || p.length > 5 || !p.all { it in '0'..'9' }) return null
        val v = p.toInt()
        return if (v in 1..65535) v else null
    }

    /** A bare IPv6 address: its compressed lower-case form, or IPv4 for an IPv4-mapped one. */
    private fun ipv6(h: String): ParsedAddress? {
        if (h.isEmpty() || '%' in h) return null
        val b = inetPton6(h) ?: return null
        if ((0 until 10).all { b[it] == 0.toByte() } && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()) {
            return ParsedAddress(dotted(b), null, ParsedAddress.Kind.IPV4)
        }
        return ParsedAddress(inetNtop6(b), null, ParsedAddress.Kind.IPV6)
    }

    private fun dotted(b: ByteArray): String = (12 until 16).joinToString(".") { (b[it].toInt() and 0xFF).toString() }

    /** BSD's inet_aton: decimal, octal (leading 0) or hex (0x) parts, one to four of them. */
    internal fun acceptedByInetAton(h: String): Boolean {
        var i = 0
        var parts = 0
        var value: Long
        var digit: Boolean
        while (true) {
            if (i >= h.length || h[i] !in '0'..'9') return false
            value = 0
            var base = 10
            digit = false
            if (h[i] == '0') {
                i++
                if (i < h.length && (h[i] == 'x' || h[i] == 'X')) {
                    base = 16
                    i++
                } else {
                    base = 8
                    digit = true
                }
            }
            while (i < h.length) {
                val c = h[i]
                if (c in '0'..'9') {
                    if (base == 8 && (c == '8' || c == '9')) return false
                    value = value * base + (c - '0')
                } else if (base == 16 && (c in 'a'..'f' || c in 'A'..'F')) {
                    value = (value shl 4) or (c.lowercaseChar() - 'a' + 10).toLong()
                } else {
                    break
                }
                if (value > MAX_TRACKED) value = MAX_TRACKED // past every part's range; keeps it from overflowing
                digit = true
                i++
            }
            if (i < h.length && h[i] == '.') {
                if (parts >= 3 || value > 0xFF) return false
                parts++
                i++
            } else {
                break
            }
        }
        if (i < h.length) return false // a trailing character (whitespace never reaches this parser)
        if (!digit) return false
        return when (parts + 1) {
            1 -> true
            2 -> value <= 0xFFFFFF
            3 -> value <= 0xFFFF
            else -> value <= 0xFF
        }
    }

    private const val MAX_TRACKED = 0xF_FFFF_FFFFL

    /** BSD's inet_pton for AF_INET6: 16 bytes, or null. */
    internal fun inetPton6(src: String): ByteArray? {
        val tmp = ByteArray(16)
        var tp = 0
        val endp = 16
        var colonp = -1
        var i = 0
        if (src.isNotEmpty() && src[0] == ':') {
            if (src.length < 2 || src[1] != ':') return null
            i = 1
        }
        var curtok = i
        var seenXdigits = 0
        var value = 0
        while (i < src.length) {
            val ch = src[i++]
            val digit = when (ch) {
                in '0'..'9' -> ch - '0'
                in 'a'..'f' -> ch - 'a' + 10
                in 'A'..'F' -> ch - 'A' + 10
                else -> -1
            }
            if (digit >= 0) {
                value = (value shl 4) or digit
                if (++seenXdigits > 4) return null
                continue
            }
            if (ch == ':') {
                curtok = i
                if (seenXdigits == 0) {
                    if (colonp >= 0) return null
                    colonp = tp
                    continue
                } else if (i >= src.length) {
                    return null
                }
                if (tp + 2 > endp) return null
                tmp[tp++] = (value shr 8).toByte()
                tmp[tp++] = value.toByte()
                seenXdigits = 0
                value = 0
                continue
            }
            if (ch == '.' && tp + 4 <= endp) {
                val v4 = inetPton4(src.substring(curtok))
                if (v4 != null) {
                    v4.copyInto(tmp, tp)
                    tp += 4
                    seenXdigits = 0
                    break
                }
            }
            return null
        }
        if (seenXdigits > 0) {
            if (tp + 2 > endp) return null
            tmp[tp++] = (value shr 8).toByte()
            tmp[tp++] = value.toByte()
        }
        if (colonp >= 0) {
            val n = tp - colonp
            if (tp == endp) return null
            for (k in 1..n) {
                tmp[endp - k] = tmp[colonp + n - k]
                tmp[colonp + n - k] = 0
            }
            tp = endp
        }
        return if (tp == endp) tmp else null
    }

    /** BSD's inet_pton for AF_INET: exactly four decimal octets; leading zeros are accepted ("::01.2.3.4" parses in the vectors). */
    private fun inetPton4(src: String): ByteArray? {
        val tmp = ByteArray(4)
        var tp = 0
        var sawDigit = false
        var octets = 0
        var current = 0
        for (ch in src) {
            if (ch in '0'..'9') {
                val next = current * 10 + (ch - '0')
                if (next > 255) return null
                current = next
                tmp[tp] = current.toByte()
                if (!sawDigit) {
                    if (++octets > 4) return null
                    sawDigit = true
                }
            } else if (ch == '.' && sawDigit) {
                if (octets == 4) return null
                tp++
                current = 0
                sawDigit = false
            } else {
                return null
            }
        }
        return if (octets < 4) null else tmp
    }

    /** BSD's inet_ntop for AF_INET6: the longest run of two or more zero words as "::", lower case. */
    internal fun inetNtop6(b: ByteArray): String {
        val words = IntArray(8) { ((b[2 * it].toInt() and 0xFF) shl 8) or (b[2 * it + 1].toInt() and 0xFF) }
        var bestBase = -1
        var bestLen = 0
        var curBase = -1
        var curLen = 0
        for (i in 0 until 8) {
            if (words[i] == 0) {
                if (curBase == -1) {
                    curBase = i
                    curLen = 1
                } else {
                    curLen++
                }
            } else if (curBase != -1) {
                if (bestBase == -1 || curLen > bestLen) {
                    bestBase = curBase
                    bestLen = curLen
                }
                curBase = -1
            }
        }
        if (curBase != -1 && (bestBase == -1 || curLen > bestLen)) {
            bestBase = curBase
            bestLen = curLen
        }
        if (bestBase != -1 && bestLen < 2) bestBase = -1
        val out = StringBuilder()
        for (i in 0 until 8) {
            if (bestBase != -1 && i >= bestBase && i < bestBase + bestLen) {
                if (i == bestBase) out.append(':')
                continue
            }
            if (i != 0) out.append(':')
            if (i == 6 && bestBase == 0 &&
                (bestLen == 6 || (bestLen == 7 && words[7] != 0x0001) || (bestLen == 5 && words[5] == 0xFFFF))
            ) {
                out.append(dotted(b))
                return out.toString()
            }
            out.append(Integer.toHexString(words[i]))
        }
        if (bestBase != -1 && bestBase + bestLen == 8) out.append(':')
        return out.toString()
    }
}
