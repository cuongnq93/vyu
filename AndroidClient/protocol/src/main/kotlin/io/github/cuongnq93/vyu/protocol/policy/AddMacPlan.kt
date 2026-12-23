package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.Outcome
import io.github.cuongnq93.vyu.protocol.pairing.AddressParser
import io.github.cuongnq93.vyu.protocol.pairing.PairLink
import io.github.cuongnq93.vyu.protocol.pairing.PairingCode
import io.github.cuongnq93.vyu.protocol.pairing.SafeText
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import io.github.cuongnq93.vyu.protocol.saved.hostPort

/** What the Add a Mac sheet's button does with what was typed (spec Q6). */
sealed interface AddMacPlan {
    /**
     * A pasted vyu://pair link: acted on only after the person confirms it (never dialed by itself); then pair through the link's addresses, pinned to its key, whatever the tabs hold.
     */
    data class Link(val link: PairLink) : AddMacPlan

    /** An address and nothing else: a session that takes any trusted saved Mac's key (PinSet), else the ask. */
    data class Connect(val host: String, val port: Int) : AddMacPlan

    /** An address and a password: [pin] a saved Mac's key when it was reached there, else any key (probed first). */
    data class Password(val host: String, val port: Int, val pin: PasswordPin) : AddMacPlan

    /**
     * An address and the 12 digits, checked: [pin] a saved Mac's key when it was reached there, else any key
     * (probed first). Never [PasswordPin.CodeOnly]: the code itself proves the Mac. [replaces]: the one saved
     * Mac suspected at this address (it answered with another key: set up again), whose record the pairing replaces.
     */
    data class Code(val host: String, val port: Int, val code: String, val pin: PasswordPin, val replaces: String? = null) : AddMacPlan

    data class Invalid(val why: Why) : AddMacPlan

    enum class Why { ADDRESS, LINK, CODE_LENGTH, CODE_TYPO }
}

/** What the sheet's button does ([AddMacPlans.route]). */
sealed interface AddMacStep {
    /** Pair through the link's addresses (the button was the confirmation). */
    data class PairByLink(val link: PairLink) : AddMacStep

    data class Connect(val host: String, val port: Int) : AddMacStep

    /** The password's proof, only to [pin] (a key, or any key a probe sees first). */
    data class SendPassword(val host: String, val port: Int, val pin: PasswordPin) : AddMacStep

    data class SendCode(val host: String, val port: Int, val code: String, val pin: PasswordPin, val replaces: String?) : AddMacStep

    /** No password may go: nothing is sent, and the sheet shows [why] on its Code tab. */
    data class CodeOnly(val why: CodeOnlyReason) : AddMacStep

    data class Invalid(val why: AddMacPlan.Why) : AddMacStep

    /** A pause's or a busy's wait is still running: nothing goes. */
    data object Waiting : AddMacStep
}

object AddMacPlans {
    /** Whether the address field holds a vyu://pair link rather than an address (the sheet hides its tabs). */
    fun isLink(text: String): Boolean = text.trim().startsWith("vyu://", ignoreCase = true)

    /** Whether a password was typed: something other than whitespace. Reads [typed] without copying it. */
    fun passwordTyped(typed: CharArray): Boolean = typed.any { !SafeText.isWhitespace(it.code) }

    /** Runs [act] with whether [password] holds a password, and zeroes it whatever happens: every branch of the sheet's button. */
    inline fun <T> consume(password: CharArray, act: (passwordTyped: Boolean) -> T): T =
        try {
            act(passwordTyped(password))
        } finally {
            password.fill('\u0000')
        }

    /** The pin a code goes to: where a password would get the code alone, any key (the code proves the Mac). */
    fun codePin(pin: PasswordPin): PasswordPin = if (pin is PasswordPin.CodeOnly) PasswordPin.AnyKey else pin

    /**
     * The record a code's pairing at [hostPort] replaces: the one saved Mac there when it is suspected (a Mac set
     * up again); none where two Macs or the guest share the host (OTHER_MAC: a look-alike may be one of them).
     */
    fun replacedAt(hostPort: String, saved: SavedMacs, suspected: Set<String>, guest: GuestMac?): String? =
        if (PasswordCopy.pinForAddress(hostPort, saved, suspected, guest) == PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY)) {
            PasswordCopy.macAt(hostPort, saved)?.macID
        } else {
            null
        }

    /**
     * A code pinned to a saved Mac's key [pin] met another key at its address: that Mac may have been set up
     * again, so it is suspected (as a row's refused key makes it), and the next code there pairs with any key
     * in place of its record ([replacedAt]). Any key, or a key no saved Mac has (the guest's): nobody.
     */
    fun suspectOnOtherKey(pin: PasswordPin, saved: SavedMacs): String? =
        (pin as? PasswordPin.Key)?.let { saved.byFingerprint(it.fingerprint)?.macID }

    /** The key a first probe at [label] (host:port) saw, which the next password try there pins (R11). */
    data class Probed(val label: String, val key: PasswordPin.Key)

    /**
     * What the sheet's button does with [plan] (Task 15's review): a link pairs by the link (this route runs
     * only from the button, so nothing pasted dials by itself); a password with no key to pin sends nothing
     * and goes to the Code tab; one inside a pause's or busy's wait waits; else it goes to the key the plan
     * pins, or, for any key at the address a first try probed, that key ([probed]).
     */
    fun route(plan: AddMacPlan, retryAtMs: Long?, nowMs: Long, probed: Probed?): AddMacStep = when (plan) {
        is AddMacPlan.Link -> AddMacStep.PairByLink(plan.link)
        is AddMacPlan.Connect -> AddMacStep.Connect(plan.host, plan.port)
        is AddMacPlan.Invalid -> AddMacStep.Invalid(plan.why)
        is AddMacPlan.Code -> AddMacStep.SendCode(plan.host, plan.port, plan.code, codePin(plan.pin), plan.replaces)
        is AddMacPlan.Password -> when (val pin = plan.pin) {
            is PasswordPin.CodeOnly -> AddMacStep.CodeOnly(pin.why)
            else -> if (retryAtMs != null && nowMs < retryAtMs) {
                AddMacStep.Waiting
            } else {
                val label = hostPort(plan.host, plan.port)
                AddMacStep.SendPassword(plan.host, plan.port, if (pin == PasswordPin.AnyKey && probed?.label == label) probed.key else pin)
            }
        }
    }

    /**
     * [suspected] (Macs that answered with another key) and [guest] reach [PasswordCopy.pinForAddress], so a
     * password typed at a suspected Mac's address, or at one shared with the guest, is the code alone.
     */
    fun decide(
        address: String,
        tab: PairingTab,
        passwordTyped: Boolean,
        code: String,
        saved: SavedMacs,
        suspected: Set<String>,
        guest: GuestMac?,
    ): AddMacPlan {
        val text = address.trim()
        if (isLink(text)) {
            return when (val l = PairLink.parse(text)) {
                is Outcome.Ok -> AddMacPlan.Link(l.value)
                is Outcome.Err -> AddMacPlan.Invalid(AddMacPlan.Why.LINK)
            }
        }
        val parsed = (AddressParser.parse(text) as? Outcome.Ok)?.value ?: return AddMacPlan.Invalid(AddMacPlan.Why.ADDRESS)
        val port = parsed.port ?: RemoteDialPolicy.DEFAULT_PORT
        val pin = PasswordCopy.pinForAddress(hostPort(parsed.host, port), saved, suspected, guest)
        // Text that names no host the pin rule can read: the address's own error, never a dial.
        if (pin == PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)) return AddMacPlan.Invalid(AddMacPlan.Why.ADDRESS)
        return when {
            // A CodeOnly pin stays on the plan: the sheet says why and shows no password field.
            tab == PairingTab.PASSWORD && passwordTyped -> AddMacPlan.Password(parsed.host, port, pin)
            tab == PairingTab.CODE && code.isNotBlank() -> when (val c = PairingCode.check(code)) {
                // The code proves the Mac: where a password would get the code alone, the code goes to any key.
                is PairingCode.Check.Ok -> AddMacPlan.Code(
                    parsed.host, port, c.code, codePin(pin), replacedAt(hostPort(parsed.host, port), saved, suspected, guest),
                )
                PairingCode.Check.Length -> AddMacPlan.Invalid(AddMacPlan.Why.CODE_LENGTH)
                PairingCode.Check.Typo -> AddMacPlan.Invalid(AddMacPlan.Why.CODE_TYPO)
            }
            else -> AddMacPlan.Connect(parsed.host, port)
        }
    }
}
