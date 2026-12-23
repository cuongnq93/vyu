package io.github.cuongnq93.vyu.protocol.discovery

import java.io.ByteArrayOutputStream

/**
 * The one question this client asks the network itself: the PTR records of a DNS-SD service type in
 * .local (RFC 6763 §4.1). Sent to the mDNS group from a port other than 5353 it is a "legacy unicast"
 * query (RFC 6762 §6.7), which a responder answers straight back to that port, repeating [ptr]'s ID;
 * DnsMessage reads the answer.
 */
object DnsQuery {
    /**
     * [serviceType] like "_vyu._tcp"; [id]'s low 16 bits go in the header. Flags 0 (a standard
     * query), one question, no other record. A label that is empty or longer than 63 bytes is no
     * service type: IllegalArgumentException.
     */
    fun ptr(serviceType: String, id: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf((id ushr 8).toByte(), id.toByte(), 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        for (label in "$serviceType.local".split('.')) {
            val bytes = label.toByteArray(Charsets.UTF_8)
            require(bytes.size in 1..63) { "not a service type: $serviceType" }
            out.write(bytes.size)
            out.write(bytes)
        }
        // The root label, then QTYPE and QCLASS.
        out.write(byteArrayOf(0, 0, DnsMessage.TYPE_PTR.toByte(), 0, DnsMessage.CLASS_IN.toByte()))
        return out.toByteArray()
    }
}
