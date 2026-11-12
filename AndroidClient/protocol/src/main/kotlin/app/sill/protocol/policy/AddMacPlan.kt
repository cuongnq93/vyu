package app.sill.protocol.policy

import app.sill.protocol.Outcome
import app.sill.protocol.pairing.AddressParser
import app.sill.protocol.pairing.PairLink
import app.sill.protocol.pairing.PairingCode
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

    /** An address and the 12 digits, checked: [pin] as for a password. */
    data class Code(val host: String, val port: Int, val code: String, val pin: PasswordPin) : AddMacPlan

    data class Invalid(val why: Why) : AddMacPlan

    enum class Why { ADDRESS, LINK, CODE_LENGTH, CODE_TYPO }
}

object AddMacPlans {
    /** An address typed without a port: the remote door's. */
    const val DEFAULT_PORT = 7455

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
        if (text.startsWith("sill://", ignoreCase = true)) {
            return when (val l = PairLink.parse(text)) {
                is Outcome.Ok -> AddMacPlan.Link(l.value)
                is Outcome.Err -> AddMacPlan.Invalid(AddMacPlan.Why.LINK)
            }
        }
        val parsed = (AddressParser.parse(text) as? Outcome.Ok)?.value ?: return AddMacPlan.Invalid(AddMacPlan.Why.ADDRESS)
        val port = parsed.port ?: DEFAULT_PORT
        fun pin() = PasswordCopy.pinForAddress(hostPort(parsed.host, port), saved, suspected, guest)
        return when {
            tab == PairingTab.PASSWORD && passwordTyped -> AddMacPlan.Password(parsed.host, port, pin())
            tab == PairingTab.CODE && code.isNotBlank() -> when (val c = PairingCode.check(code)) {
                is PairingCode.Check.Ok -> AddMacPlan.Code(parsed.host, port, c.code, pin())
                PairingCode.Check.Length -> AddMacPlan.Invalid(AddMacPlan.Why.CODE_LENGTH)
                PairingCode.Check.Typo -> AddMacPlan.Invalid(AddMacPlan.Why.CODE_TYPO)
            }
            else -> AddMacPlan.Connect(parsed.host, port)
        }
    }
}
