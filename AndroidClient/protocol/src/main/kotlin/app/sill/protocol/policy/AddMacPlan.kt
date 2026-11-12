package app.sill.protocol.policy

import app.sill.protocol.Outcome
import app.sill.protocol.pairing.AddressParser
import app.sill.protocol.pairing.PairLink
import app.sill.protocol.pairing.PairingCode
import app.sill.protocol.pairing.SafeText
import app.sill.protocol.saved.SavedMacs
import app.sill.protocol.saved.hostPort

/** What the Add a Mac sheet's button does with what was typed (spec Q6). */
sealed interface AddMacPlan {
    /**
     * A pasted sill://pair link: acted on only after the person confirms it (never dialed by itself); then pair through the link's addresses, pinned to its key, whatever the tabs hold.
     */
    data class Link(val link: PairLink) : AddMacPlan

    /** An address and nothing else: a session that takes any trusted saved Mac's key (PinSet), else the ask. */
    data class Connect(val host: String, val port: Int) : AddMacPlan

    /** An address and a password: [pin] a saved Mac's key when it was reached there, else any key (probed first). */
    data class Password(val host: String, val port: Int, val pin: PasswordPin) : AddMacPlan

    /**
     * An address and the 12 digits, checked: [pin] a saved Mac's key when it was reached there, else any key
     * (probed first). Never [PasswordPin.CodeOnly]: the code itself proves the Mac.
     */
    data class Code(val host: String, val port: Int, val code: String, val pin: PasswordPin) : AddMacPlan

    data class Invalid(val why: Why) : AddMacPlan

    enum class Why { ADDRESS, LINK, CODE_LENGTH, CODE_TYPO }
}

object AddMacPlans {
    /** An address typed without a port: the remote door's. */
    const val DEFAULT_PORT = 7455

    /** Whether the address field holds a sill://pair link rather than an address (the sheet hides its tabs). */
    fun isLink(text: String): Boolean = text.trim().startsWith("sill://", ignoreCase = true)

    /** Whether a password was typed: something other than whitespace. Reads [typed] without copying it. */
    fun passwordTyped(typed: CharArray): Boolean = typed.any { !SafeText.isWhitespace(it.code) }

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
        val port = parsed.port ?: DEFAULT_PORT
        val pin = PasswordCopy.pinForAddress(hostPort(parsed.host, port), saved, suspected, guest)
        // Text that names no host the pin rule can read: the address's own error, never a dial.
        if (pin == PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)) return AddMacPlan.Invalid(AddMacPlan.Why.ADDRESS)
        return when {
            // A CodeOnly pin stays on the plan: the sheet says why and shows no password field.
            tab == PairingTab.PASSWORD && passwordTyped -> AddMacPlan.Password(parsed.host, port, pin)
            tab == PairingTab.CODE && code.isNotBlank() -> when (val c = PairingCode.check(code)) {
                // The code proves the Mac: where a password would get the code alone, the code goes to any key.
                is PairingCode.Check.Ok -> AddMacPlan.Code(parsed.host, port, c.code, if (pin is PasswordPin.CodeOnly) PasswordPin.AnyKey else pin)
                PairingCode.Check.Length -> AddMacPlan.Invalid(AddMacPlan.Why.CODE_LENGTH)
                PairingCode.Check.Typo -> AddMacPlan.Invalid(AddMacPlan.Why.CODE_TYPO)
            }
            else -> AddMacPlan.Connect(parsed.host, port)
        }
    }
}
