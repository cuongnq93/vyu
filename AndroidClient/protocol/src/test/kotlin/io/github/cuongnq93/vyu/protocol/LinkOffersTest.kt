package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.policy.LinkOffers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LinkOffersTest {
    private val fp = ByteArray(32) { 3 }
    private val secret = Base64Url.encode(ByteArray(16) { 9 })
    private val good = "vyu://pair?v=1&m=${MacId.make(fp)}&k=${Base64Url.encode(fp)}&s=$secret&n=Studio&p=7455&a=100.64.0.1"

    @Test fun onlyAViewIntentsData() {
        assertEquals(good, LinkOffers.fromIntent("android.intent.action.VIEW", good))
        assertNull(LinkOffers.fromIntent("android.intent.action.MAIN", good))
        assertNull(LinkOffers.fromIntent("android.intent.action.SEND", good))
        assertNull(LinkOffers.fromIntent(null, good))
        assertNull(LinkOffers.fromIntent("android.intent.action.VIEW", null))
    }

    @Test fun aGoodLinkReads() = assertEquals("Studio", LinkOffers.read(good)!!.name)

    @Test fun anythingElseIsNoOffer() {
        assertNull(LinkOffers.read(null))
        assertNull(LinkOffers.read(""))
        assertNull(LinkOffers.read("https://example.com"))
        assertNull(LinkOffers.read("vyu://pair?v=2"))
        assertNull(LinkOffers.read(good + "&x=" + "a".repeat(LinkOffers.MAX_LENGTH)))
        assertNotNull(LinkOffers.read(good + "&x=1"))
    }

    @Test fun theDialogsAddressHoldsNoSecret() {
        val shown = LinkOffers.address(LinkOffers.read(good)!!)
        assertEquals("100.64.0.1", shown)
        assertFalse(shown!!.contains(secret))
    }

    @Test fun theSameLinkIsTheSameOffer() {
        val a = LinkOffers.read(good)!!
        assertEquals(true, LinkOffers.same(a, LinkOffers.read(good)!!))
        assertEquals(false, LinkOffers.same(a, LinkOffers.read(good.replace("n=Studio", "n=Other"))!!))
        assertEquals(false, LinkOffers.same(a, null))
    }
}
