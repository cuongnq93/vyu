package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.pairing.PairLink
import io.github.cuongnq93.vyu.protocol.pairing.PairLinkMask
import io.github.cuongnq93.vyu.protocol.pairing.PairingCode
import io.github.cuongnq93.vyu.protocol.pairing.ParsedAddress
import io.github.cuongnq93.vyu.protocol.policy.AddMacPlan
import io.github.cuongnq93.vyu.protocol.policy.AddMacPlans
import io.github.cuongnq93.vyu.protocol.policy.AddMacStep
import io.github.cuongnq93.vyu.protocol.policy.CodeOnlyReason
import io.github.cuongnq93.vyu.protocol.policy.GuestMac
import io.github.cuongnq93.vyu.protocol.policy.LinkPairing
import io.github.cuongnq93.vyu.protocol.policy.PairingTab
import io.github.cuongnq93.vyu.protocol.policy.PasswordCopy
import io.github.cuongnq93.vyu.protocol.policy.PasswordPin
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import java.io.IOException
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Add a Mac sheet's rules (Task 15's review): the name's resolved address, a Mac set up again, the routing, the link. */
class AddMacFlowTest {
    private val fpA = Random.nextBytes(32)
    private val macA = SavedMac(MacId.make(fpA), Base64Url.encode(fpA), "Studio", Base64Url.encode(Random.nextBytes(32)), pairedAt = 1.0,
        worked = listOf("100.64.0.1:7455"))
    private val fpB = Random.nextBytes(32)
    private val macB = SavedMac(MacId.make(fpB), Base64Url.encode(fpB), "Office", Base64Url.encode(Random.nextBytes(32)), pairedAt = 2.0,
        addresses = listOf(MacAddress("100.64.0.2", null, "vpn", "Tailscale")))
    private val saved = SavedMacs(listOf(macA, macB))
    private val code = run {
        val digits = List(11) { it }.map { it % 10 }
        (digits + PairingCode.checkDigit(digits)).joinToString("")
    }

    // 1. A name that resolves to a known Mac's address.

    @Test fun aNameTypedTakesThePinItsResolvedAddressGives() {
        val text = PasswordCopy.pinForAddress("studio.example:7455", saved, emptySet(), null)
        assertEquals(PasswordPin.AnyKey, text)
        val resolved = PasswordCopy.pinForAddress("100.64.0.1:7455", saved, emptySet(), null)
        assertEquals(PasswordPin.Key(fpA), PasswordCopy.afterResolve(text, resolved))
        // A suspected Mac's address, or the guest's beside a saved Mac's: nothing goes.
        val sus = PasswordCopy.pinForAddress("100.64.0.1:7455", saved, setOf(macA.macID), null)
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY), PasswordCopy.afterResolve(text, sus))
        val g = GuestMac("G", Random.nextBytes(32), "Lab", "Lab", "100.64.0.2:5000")
        val shared = PasswordCopy.pinForAddress("100.64.0.2:7455", saved, emptySet(), g)
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC), PasswordCopy.afterResolve(text, shared))
        // An address nobody is known at stays any key; one the text already pinned keeps its pin.
        assertEquals(PasswordPin.AnyKey, PasswordCopy.afterResolve(text, PasswordPin.AnyKey))
        assertEquals(PasswordPin.Key(fpB), PasswordCopy.afterResolve(PasswordPin.Key(fpB), resolved))
        assertEquals(PasswordPin.AnyKey, PasswordCopy.afterResolve(text, PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)))
    }

    @Test fun theMacAtAnAddressIsTheOneThePinRuleReads() {
        assertEquals(macA.macID, PasswordCopy.macAt("100.64.0.1:9999", saved)?.macID)
        assertEquals(macB.macID, PasswordCopy.macAt("100.64.0.2:7455", saved)?.macID)
        assertNull(PasswordCopy.macAt("203.0.113.9:7455", saved))
        val both = SavedMacs(listOf(macA, macB.copy(worked = listOf("100.64.0.1:7455"))))
        assertNull(PasswordCopy.macAt("100.64.0.1:7455", both))
    }

    // 2. A Mac set up again: its code's pairing replaces the record it suspected.

    @Test fun aCodeAtASuspectedMacsAddressNamesTheRecordItReplaces() {
        val plan = AddMacPlans.decide("100.64.0.1", PairingTab.CODE, false, code, saved, setOf(macA.macID), null) as AddMacPlan.Code
        assertEquals(PasswordPin.AnyKey, plan.pin)
        assertEquals(macA.macID, plan.replaces)
        // Two records at the host (OTHER_MAC), the guest beside one, or nobody suspected: nothing is replaced.
        val both = SavedMacs(listOf(macA, macB.copy(worked = listOf("100.64.0.1:7455"))))
        assertNull((AddMacPlans.decide("100.64.0.1", PairingTab.CODE, false, code, both, setOf(macA.macID), null) as AddMacPlan.Code).replaces)
        val g = GuestMac("G", Random.nextBytes(32), "Lab", "Lab", "100.64.0.1:5000")
        assertNull((AddMacPlans.decide("100.64.0.1", PairingTab.CODE, false, code, saved, setOf(macA.macID), g) as AddMacPlan.Code).replaces)
        assertNull((AddMacPlans.decide("100.64.0.1", PairingTab.CODE, false, code, saved, emptySet(), null) as AddMacPlan.Code).replaces)
    }

    @Test fun aCodeAfterAResolveReplacesTheSuspectedMacThere() {
        assertEquals(macA.macID, AddMacPlans.replacedAt("100.64.0.1:7455", saved, setOf(macA.macID), null))
        assertNull(AddMacPlans.replacedAt("100.64.0.1:7455", saved, emptySet(), null))
    }

    // 8. The routing of the sheet's button.

    private fun route(address: String, tab: PairingTab, password: String, code: String = "", retryAtMs: Long? = null, nowMs: Long = 0,
                      probed: AddMacPlans.Probed? = null, suspected: Set<String> = emptySet()): Pair<AddMacStep, CharArray> {
        val typed = password.toCharArray()
        val step = AddMacPlans.consume(typed) { pw -> AddMacPlans.route(AddMacPlans.decide(address, tab, pw, code, saved, suspected, null), retryAtMs, nowMs, probed) }
        return step to typed
    }

    @Test fun everyBranchZeroesThePassword() {
        val link = PairLink.create(fpA, ByteArray(16), "Studio", 7455, emptyList()).url
        val cases = listOf(
            route(link, PairingTab.PASSWORD, "hunter2hunter2"),
            route("100.64.0.1", PairingTab.PASSWORD, ""),
            route("100.64.0.1", PairingTab.PASSWORD, "hunter2hunter2"),
            route("100.64.0.1", PairingTab.PASSWORD, "hunter2hunter2", suspected = setOf(macA.macID)),
            route("100.64.0.1", PairingTab.PASSWORD, "hunter2hunter2", retryAtMs = 10, nowMs = 5),
            route("100.64.0.1", PairingTab.CODE, "hunter2hunter2", code),
            route("1.2.3", PairingTab.PASSWORD, "hunter2hunter2"),
        )
        for ((_, typed) in cases) assertTrue(typed.all { it == '\u0000' })
        val thrown = "secret".toCharArray()
        try { AddMacPlans.consume(thrown) { throw IllegalStateException() } } catch (_: IllegalStateException) {}
        assertTrue(thrown.all { it == '\u0000' })
    }

    @Test fun aLinkPairsOnlyThroughTheButtonsRoute() {
        // Typing or pasting only reads it (isLink); the button's route is what pairs, and it never dials anything else.
        val link = PairLink.create(fpA, ByteArray(16), "Studio", 7455, emptyList()).url
        assertTrue(AddMacPlans.isLink(link))
        val step = route(link, PairingTab.PASSWORD, "pw").first as AddMacStep.PairByLink
        assertArrayEquals(fpA, step.link.fingerprint)
    }

    @Test fun aCodeOnlyPinSendsNothingAndGoesToTheCodeTab() {
        assertEquals(AddMacStep.CodeOnly(CodeOnlyReason.NEW_KEY), route("100.64.0.1", PairingTab.PASSWORD, "pw", suspected = setOf(macA.macID)).first)
    }

    @Test fun aPasswordGoesToTheKnownKeyOrTheKeyAFirstProbeSaw() {
        assertEquals(AddMacStep.SendPassword("100.64.0.1", 7455, PasswordPin.Key(fpA)), route("100.64.0.1", PairingTab.PASSWORD, "pw").first)
        assertEquals(AddMacStep.SendPassword("203.0.113.9", 7455, PasswordPin.AnyKey), route("203.0.113.9", PairingTab.PASSWORD, "pw").first)
        // R11: a second try at the same address pins the key the first probe saw; another address probes afresh.
        val seen = PasswordPin.Key(fpB)
        assertEquals(AddMacStep.SendPassword("203.0.113.9", 7455, seen),
            route("203.0.113.9", PairingTab.PASSWORD, "pw", probed = AddMacPlans.Probed("203.0.113.9:7455", seen)).first)
        assertEquals(AddMacStep.SendPassword("203.0.113.9", 7455, PasswordPin.AnyKey),
            route("203.0.113.9", PairingTab.PASSWORD, "pw", probed = AddMacPlans.Probed("203.0.113.8:7455", seen)).first)
        // A known Mac's key beats a probe's.
        assertEquals(AddMacStep.SendPassword("100.64.0.1", 7455, PasswordPin.Key(fpA)),
            route("100.64.0.1", PairingTab.PASSWORD, "pw", probed = AddMacPlans.Probed("100.64.0.1:7455", seen)).first)
    }

    @Test fun aPasswordWaitsOutAPauseAndACodeDoesNot() {
        assertEquals(AddMacStep.Waiting, route("100.64.0.1", PairingTab.PASSWORD, "pw", retryAtMs = 10, nowMs = 5).first)
        assertTrue(route("100.64.0.1", PairingTab.PASSWORD, "pw", retryAtMs = 10, nowMs = 10).first is AddMacStep.SendPassword)
        assertEquals(AddMacStep.SendCode("100.64.0.1", 7455, code, PasswordPin.Key(fpA), null),
            route("100.64.0.1", PairingTab.CODE, "", code, retryAtMs = 10, nowMs = 5).first)
    }

    @Test fun nothingToPairWithConnectsAndBadTextIsAnError() {
        assertEquals(AddMacStep.Connect("100.64.0.1", 7455), route("100.64.0.1", PairingTab.PASSWORD, " ").first)
        assertEquals(AddMacStep.Invalid(AddMacPlan.Why.ADDRESS), route("1.2.3", PairingTab.PASSWORD, "pw").first)
    }

    // The link: its addresses one at a time, each pinned to its key.

    private val link = PairLink.create(fpA, ByteArray(16), "Studio", 7455,
        listOf(ParsedAddress("100.64.0.1", null, ParsedAddress.Kind.IPV4), ParsedAddress("192.168.1.20", null, ParsedAddress.Kind.IPV4)))
    private val candidates = RemoteDialPolicy.linkCandidates(link, emptyList())

    @Test fun everyCandidateIsPinnedToTheLinksKeyInTurn() {
        val tried = mutableListOf<Pair<String, ByteArray>>()
        val r = LinkPairing.run(candidates, link.fingerprint, { false }) { c, pin -> tried += c.key to pin; throw IOException("no") }
        assertEquals(candidates.map { it.key }, tried.map { it.first })
        for ((_, pin) in tried) assertArrayEquals(fpA, pin)
        assertEquals(LinkPairing.Result.None(otherKey = false), r)
    }

    @Test fun theFirstAnswerEndsItAndAnotherKeyIsSaid() {
        val r = LinkPairing.run(candidates, link.fingerprint, { false }) { c, _ ->
            if (c == candidates.first()) throw PinMismatchException(ByteArray(32), null) else "ok ${c.key}"
        }
        assertEquals(LinkPairing.Result.Answered(candidates[1], "ok ${candidates[1].key}"), r)
        val none = LinkPairing.run(candidates, link.fingerprint, { false }) { _, _ -> throw PinMismatchException(ByteArray(32), null) }
        assertEquals(LinkPairing.Result.None(otherKey = true), none)
        var n = 0
        LinkPairing.run(candidates, link.fingerprint, { n > 0 }) { _, _ -> n++; throw IOException() }
        assertEquals(1, n)
    }

    // Fix round 2.

    @Test fun aCodeThatMetAnotherKeyAtAKnownMacSuspectsItAndTheNextCodeReplacesIt() {
        assertEquals(macA.macID, AddMacPlans.suspectOnOtherKey(PasswordPin.Key(fpA), saved))
        // Any key (probed), or a key no saved Mac has (the guest's): nobody is suspected.
        assertNull(AddMacPlans.suspectOnOtherKey(PasswordPin.AnyKey, saved))
        assertNull(AddMacPlans.suspectOnOtherKey(PasswordPin.Key(Random.nextBytes(32)), saved))
        val next = AddMacPlans.decide("100.64.0.1", PairingTab.CODE, false, code, saved, setOf(macA.macID), null) as AddMacPlan.Code
        assertEquals(PasswordPin.AnyKey, next.pin)
        assertEquals(macA.macID, next.replaces)
    }

    @Test fun aLinksSecretIsMaskedAndItsLengthKept() {
        val secret = ByteArray(16) { 9 }
        val url = PairLink.create(fpA, secret, "Studio", 7455, listOf(ParsedAddress("100.64.0.1", null, ParsedAddress.Kind.IPV4))).url
        val masked = PairLinkMask.mask(url)
        assertEquals(url.length, masked.length)
        assertTrue(Base64Url.encode(secret) !in masked)
        assertTrue("n=Studio" in masked && "p=7455" in masked && "a=100.64.0.1" in masked && Base64Url.encode(fpA) in masked)
        assertEquals("vyu://pair?v=1&s=•••&n=X", PairLinkMask.mask("vyu://pair?v=1&s=abc&n=X"))
        assertEquals("VYU://pair?S=••&code=••••&proof=•#f", PairLinkMask.mask("VYU://pair?S=ab&code=1234&proof=x#f"))
        assertEquals("vyu://pair?s=", PairLinkMask.mask("vyu://pair?s="))
        // Not a link: as typed.
        assertEquals("100.64.0.1:7455", PairLinkMask.mask("100.64.0.1:7455"))
    }
}
