package io.github.cuongnq93.vyu.protocol.discovery

import java.net.InetAddress

/**
 * The instances of one DNS-SD service type in an mDNS response (RFC 6762, RFC 6763): above all the
 * Mac's reply to [DnsQuery.ptr], which it sends straight back to the query's port, so it reaches this
 * device on a network that keeps multicast from it. A responder puts the SRV, TXT and address records
 * beside the PTR, so every record of the answer, authority and additional sections counts. A packet is
 * read whole or not at all: anything malformed (a name or a record past the end, a pointer that does
 * not point back, more than [MAX_JUMPS] of them, a name over 255 bytes) gives no instance, and nothing
 * here throws. Addresses are made from the record's bytes, never looked up. A packet gives at most
 * [MAX_INSTANCES] instances: a Mac's reply names one, and anyone on the network can send more.
 */
object DnsMessage {
    /**
     * One instance: [name] is its first label ("TestMac1" of TestMac1._vyu._tcp.local); [port] and
     * the target whose addresses are listed come from its SRV record; [txt] is its TXT record, a key
     * without "=" mapped to null; [addresses] are the target's A records, then its AAAA records, each
     * in packet order; [ttlSeconds] is the lower of its PTR's and SRV's TTLs.
     */
    data class Instance(
        val name: String,
        val port: Int,
        val txt: Map<String, String?>,
        val addresses: List<InetAddress>,
        val ttlSeconds: Long,
    )

    internal const val TYPE_A = 1
    internal const val TYPE_PTR = 12
    internal const val TYPE_TXT = 16
    internal const val TYPE_AAAA = 28
    internal const val TYPE_SRV = 33
    internal const val CLASS_IN = 1

    /** RFC 1035's 255 bytes for a whole name; the jumps bound a chain of pointers that keeps pointing back. */
    private const val MAX_NAME = 255
    private const val MAX_JUMPS = 64

    /** The instances one packet gives at most, the first in its PTRs' order (the security review of 2026-11-08, A3). */
    const val MAX_INSTANCES = 16

    /**
     * Every instance of [serviceType] ("_vyu._tcp") the response names: a PTR record owned by
     * "‹serviceType›.local" (any case) naming "‹label›.‹serviceType›.local", and that instance's SRV
     * record with a port other than 0. Its TXT record and its target's addresses may be missing. A
     * query (the QR bit clear) or another opcode gives none, and more than [MAX_INSTANCES] give their first.
     */
    fun instances(packet: ByteArray, serviceType: String): List<Instance> = try {
        Reader(packet).instances((serviceType.split('.') + "local").map { it.lowercase() })
    } catch (e: Malformed) {
        emptyList()
    }

    private class Malformed : Exception() {
        // Thrown for every bad packet a network can send: no stack trace to fill.
        override fun fillInStackTrace(): Throwable = this
    }

    private class Srv(val port: Int, val target: List<String>, val ttl: Long)

    private class Reader(private val p: ByteArray) {
        fun instances(service: List<String>): List<Instance> {
            val flags = u16(2)
            if ((flags and 0x8000) == 0 || ((flags ushr 11) and 0xF) != 0) return emptyList()
            val questions = u16(4)
            val records = u16(6) + u16(8) + u16(10)
            var at = 12
            repeat(questions) { at = name(at).second + 4 }
            // Keyed by the name's labels in lower case: a label may hold a dot, so names are never joined.
            val ptrs = LinkedHashMap<List<String>, Pair<String, Long>>()
            val srvs = HashMap<List<String>, Srv>()
            val txts = HashMap<List<String>, Map<String, String?>>()
            val v4 = HashMap<List<String>, MutableList<InetAddress>>()
            val v6 = HashMap<List<String>, MutableList<InetAddress>>()
            repeat(records) {
                val (owner, afterName) = name(at)
                val type = u16(afterName)
                val cls = u16(afterName + 2) and 0x7FFF // the top bit is mDNS's cache-flush bit
                val ttl = u32(afterName + 4)
                val data = afterName + 10
                val end = data + u16(afterName + 8)
                if (end > p.size) throw Malformed()
                at = end
                if (cls != CLASS_IN) return@repeat
                val key = owner.map { it.lowercase() }
                when (type) {
                    TYPE_PTR -> if (key == service) {
                        val target = nameWithin(data, end)
                        val instance = target.map { it.lowercase() }
                        if (target.size == service.size + 1 && instance.drop(1) == service && instance !in ptrs) {
                            ptrs[instance] = target[0] to ttl
                        }
                    }
                    TYPE_SRV -> if (end - data >= 7 && key !in srvs) srvs[key] = Srv(u16(data + 4), nameWithin(data + 6, end).map { it.lowercase() }, ttl)
                    TYPE_TXT -> if (key !in txts) txts[key] = txt(data, end)
                    TYPE_A -> if (end - data == 4) v4.getOrPut(key) { ArrayList() }.add(InetAddress.getByAddress(p.copyOfRange(data, end)))
                    TYPE_AAAA -> if (end - data == 16) v6.getOrPut(key) { ArrayList() }.add(InetAddress.getByAddress(p.copyOfRange(data, end)))
                }
            }
            return ptrs.asSequence().mapNotNull { (key, ptr) ->
                val srv = srvs[key]?.takeIf { it.port != 0 } ?: return@mapNotNull null
                Instance(
                    name = ptr.first,
                    port = srv.port,
                    txt = txts[key] ?: emptyMap(),
                    addresses = v4[srv.target].orEmpty() + v6[srv.target].orEmpty(),
                    ttlSeconds = minOf(ptr.second, srv.ttl),
                )
            }.take(MAX_INSTANCES).toList()
        }

        /** The labels of the name at [start], and the offset just past where it is written (its first pointer, else its root label). */
        private fun name(start: Int): Pair<List<String>, Int> {
            val labels = ArrayList<String>()
            var at = start
            var end = -1
            var jumps = 0
            var length = 1
            while (true) {
                val len = u8(at)
                when {
                    len == 0 -> return labels to (if (end < 0) at + 1 else end)
                    (len and 0xC0) == 0xC0 -> {
                        val target = ((len and 0x3F) shl 8) or u8(at + 1)
                        if (target >= at || ++jumps > MAX_JUMPS) throw Malformed()
                        if (end < 0) end = at + 2
                        at = target
                    }
                    (len and 0xC0) != 0 -> throw Malformed() // the extended label types: no responder sends them
                    else -> {
                        length += len + 1
                        if (length > MAX_NAME || at + 1 + len > p.size) throw Malformed()
                        labels.add(String(p, at + 1, len, Charsets.UTF_8))
                        at += 1 + len
                    }
                }
            }
        }

        /** A name inside a record's data, which must not run past [end]. */
        private fun nameWithin(start: Int, end: Int): List<String> {
            val (labels, after) = name(start)
            if (after > end) throw Malformed()
            return labels
        }

        /** RFC 6763 §6: length-prefixed "key=value" strings; an empty one, one without a key and a repeated key are skipped. */
        private fun txt(from: Int, end: Int): Map<String, String?> {
            val out = LinkedHashMap<String, String?>()
            var at = from
            while (at < end) {
                val start = at + 1
                at = start + u8(at)
                if (at > end) throw Malformed()
                val eq = (start until at).firstOrNull { p[it] == '='.code.toByte() }
                val key = String(p, start, (eq ?: at) - start, Charsets.UTF_8)
                if (key.isEmpty() || key in out) continue
                out[key] = eq?.let { String(p, it + 1, at - it - 1, Charsets.UTF_8) }
            }
            return out
        }

        private fun u8(at: Int): Int {
            if (at < 0 || at >= p.size) throw Malformed()
            return p[at].toInt() and 0xFF
        }

        private fun u16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)

        private fun u32(at: Int): Long = (u16(at).toLong() shl 16) or u16(at + 2).toLong()
    }
}
