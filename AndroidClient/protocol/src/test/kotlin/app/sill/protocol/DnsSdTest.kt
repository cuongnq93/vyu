package app.sill.protocol

import app.sill.protocol.discovery.DnsMessage
import app.sill.protocol.discovery.DnsQuery
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Test

class DnsSdTest {
    /**
     * A Mac's answer to a legacy unicast query for _sill._tcp (the Nokia 5.4, 2026-10-26), its name,
     * model and tag replaced by text of the same length, so its name compression is the Mac's own:
     * the PTR, then SRV (port 51711, target TestMac1.local), TXT (p=1, r), another service's TXT,
     * AAAA and A, every TTL 10.
     */
    private val reply = Hex.decode(
        "123484000001000100000005055f73696c6c045f746370056c6f63616c00000c0001c00c000c00010000000a000b08546573744d616331c00cc02e00" +
            "2100010000000a001100000000c9ff08546573744d616331c017c02e001000010000000a001703703d3112723d414141414141414141414141414141" +
            "4108546573744d6163310c5f6465766963652d696e666fc012001000010000000a0029146d6f64656c3d78787878787878787878787878780a6f7378" +
            "766572733d78780869636f6c6f723d78c04b001c00010000000a0010fe80000000000000189ba001b18812b1c04b000100010000000a0004c0a80139",
    )

    @Test fun theQueryAsksForTheServicesPtrRecordsInLocal() = assertEquals(
        "123400000001000000000000055f73696c6c045f746370056c6f63616c00000c0001",
        Hex.encode(DnsQuery.ptr("_sill._tcp", 0x1234)),
    )

    @Test fun aMacsReplyNamesItsInstance() = assertEquals(
        listOf(
            DnsMessage.Instance(
                name = "TestMac1",
                port = 51711,
                txt = mapOf("p" to "1", "r" to "AAAAAAAAAAAAAAAA"),
                addresses = listOf(InetAddress.getByName("192.168.1.57"), InetAddress.getByName("fe80::189b:a001:b188:12b1")),
                ttlSeconds = 10,
            ),
        ),
        DnsMessage.instances(reply, "_sill._tcp"),
    )

    @Test fun aCutReplyNamesNothing() = assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(reply.copyOf(200), "_sill._tcp"))

    @Test fun aQueryNamesNothing() {
        val query = reply.copyOf().also { it[2] = 0 }
        assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(query, "_sill._tcp"))
    }

    @Test fun anotherServiceTypeNamesNothing() = assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(reply, "_other._tcp"))

    @Test fun aPointerAtItselfNamesNothing() {
        // The PTR's instance name ends in the pointer c0 0c at offsets 55-56: make it point at offset 55, itself.
        val looped = reply.copyOf().also { it[56] = 55 }
        assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(looped, "_sill._tcp"))
    }

    @Test fun aPointerForwardNamesNothingEvenAtAWholeName() {
        // The same pointer aimed past itself, at a whole "_sill._tcp.local" written after the records:
        // it would read fine, so only the rule that a pointer points back refuses it.
        val tail = Hex.decode("055f73696c6c045f746370056c6f63616c00")
        val forward = (reply + tail).also { it[56] = reply.size.toByte() }
        assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(forward, "_sill._tcp"))
        // And with the pointer back at the question's name, as the Mac wrote it, the same bytes name the instance.
        assertEquals(1, DnsMessage.instances(reply + tail, "_sill._tcp").size)
    }

    @Test(timeout = 2_000)
    fun aChainOfPointersThatKeepsPointingBackStops() {
        // One record whose name is "a" then a pointer back to that "a": every jump points back, forever.
        val packet = Hex.decode("000084000000000100000000" + "0161c00c" + "000c0001" + "0000000a" + "0000")
        assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(packet, "_sill._tcp"))
    }

    @Test fun anInstanceNeedsItsSrvAndAPortButNotItsTxtOrAddresses() {
        val instance = "Studio._sill._tcp.local"
        assertEquals(
            listOf(DnsMessage.Instance("Studio", 7455, emptyMap(), emptyList(), 120)),
            DnsMessage.instances(response(ptr(instance), srv(instance, 7455, "studio.local")), "_sill._tcp"),
        )
        assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(response(ptr(instance)), "_sill._tcp"))
        assertEquals(emptyList<DnsMessage.Instance>(), DnsMessage.instances(response(ptr(instance), srv(instance, 0, "studio.local")), "_sill._tcp"))
    }

    @Test fun namesCompareWithoutCaseAndTheTtlIsThePtrsOrTheSrvsWhicheverIsLower() {
        val packet = response(
            ptr("_SILL._TCP.local", "Studio._sill._tcp.LOCAL", ttl = 120),
            // A multicast record carries the cache-flush bit in its class.
            srv("studio._Sill._tcp.local", 7455, "Studio.local", ttl = 10, cls = 0x8001),
            a("STUDIO.local", 10, 0, 0, 2),
            a("studio.local", 10, 0, 0, 3),
        )
        assertEquals(
            listOf(DnsMessage.Instance("Studio", 7455, emptyMap(), listOf(InetAddress.getByName("10.0.0.2"), InetAddress.getByName("10.0.0.3")), 10)),
            DnsMessage.instances(packet, "_sill._tcp"),
        )
    }

    @Test fun txtEntriesAreKeyAndValueOrAKeyAlone() {
        val instance = "Studio._sill._tcp.local"
        val packet = response(ptr(instance), srv(instance, 7455, "studio.local"), txt(instance, "p=0", "flag", "", "=x", "p=1", "e="))
        assertEquals(mapOf("p" to "0", "flag" to null, "e" to ""), DnsMessage.instances(packet, "_sill._tcp").single().txt)
    }

    @Test fun twoInstancesComeInTheirPtrsOrder() {
        val packet = response(
            ptr("Mini._sill._tcp.local"),
            ptr("Studio._sill._tcp.local"),
            srv("Studio._sill._tcp.local", 1, "studio.local"),
            srv("Mini._sill._tcp.local", 2, "mini.local"),
        )
        assertEquals(listOf("Mini", "Studio"), DnsMessage.instances(packet, "_sill._tcp").map { it.name })
    }

    @Test fun aPacketGivesAtMostSixteenInstancesTheFirstInItsPtrsOrder() {
        val names = (1..40).map { "Mac$it" }
        val records = names.map { ptr("$it._sill._tcp.local") } + names.map { srv("$it._sill._tcp.local", 7455, "$it.local") }
        val instances = DnsMessage.instances(response(*records.toTypedArray()), "_sill._tcp")
        assertEquals(DnsMessage.MAX_INSTANCES, instances.size)
        assertEquals(16, DnsMessage.MAX_INSTANCES)
        assertEquals(names.take(16), instances.map { it.name })
    }

    @Test fun aPtrWithoutItsSrvTakesNoPlaceAmongTheSixteen() {
        // Ten PTRs with no SRV, then twenty whole instances: the sixteen are the first whole ones.
        val bare = (1..10).map { ptr("Bare$it._sill._tcp.local") }
        val names = (1..20).map { "Mac$it" }
        val records = bare + names.map { ptr("$it._sill._tcp.local") } + names.map { srv("$it._sill._tcp.local", 7455, "$it.local") }
        assertEquals(names.take(16), DnsMessage.instances(response(*records.toTypedArray()), "_sill._tcp").map { it.name })
    }

    // A response of whole records, every name written out.

    private fun response(vararg records: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, records.size.toByte(), 0, 0, 0, 0))
        for (r in records) out.write(r)
        return out.toByteArray()
    }

    private fun name(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (label in text.split('.')) {
            val bytes = label.toByteArray(Charsets.UTF_8)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0)
        return out.toByteArray()
    }

    private fun record(owner: String, type: Int, ttl: Long, data: ByteArray, cls: Int = 1): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(name(owner))
        out.write(
            byteArrayOf(
                (type ushr 8).toByte(), type.toByte(), (cls ushr 8).toByte(), cls.toByte(),
                (ttl ushr 24).toByte(), (ttl ushr 16).toByte(), (ttl ushr 8).toByte(), ttl.toByte(),
                (data.size ushr 8).toByte(), data.size.toByte(),
            ),
        )
        out.write(data)
        return out.toByteArray()
    }

    private fun ptr(instance: String) = ptr("_sill._tcp.local", instance)

    private fun ptr(owner: String, instance: String, ttl: Long = 120) = record(owner, 12, ttl, name(instance))

    private fun srv(owner: String, port: Int, target: String, ttl: Long = 120, cls: Int = 1) =
        record(owner, 33, ttl, byteArrayOf(0, 0, 0, 0, (port ushr 8).toByte(), port.toByte()) + name(target), cls)

    private fun txt(owner: String, vararg entries: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (e in entries) {
            val bytes = e.toByteArray(Charsets.UTF_8)
            out.write(bytes.size)
            out.write(bytes)
        }
        return record(owner, 16, 120, out.toByteArray())
    }

    private fun a(owner: String, vararg octets: Int) = record(owner, 1, 120, ByteArray(4) { octets[it].toByte() })
}
