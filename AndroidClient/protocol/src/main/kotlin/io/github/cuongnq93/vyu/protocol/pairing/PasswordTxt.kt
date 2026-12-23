package io.github.cuongnq93.vyu.protocol.pairing

/**
 * The Bonjour TXT record's `w` (Pairing.swift's PasswordTXT, password spec §4.6): "1" when the Mac's
 * home door takes kind 19's second generation. Every TLS home door of a Vyu that has it carries it,
 * a password set or not. Keys "w", else "W", as HomeDoor reads `p`.
 */
object PasswordTxt {
    const val TXT_KEY = "w"
    const val VALUE = "1"

    fun takesPassword(txt: Map<String, String?>): Boolean {
        val key = when {
            txt.containsKey(TXT_KEY) -> TXT_KEY
            txt.containsKey(TXT_KEY.uppercase()) -> TXT_KEY.uppercase()
            else -> return false
        }
        return txt[key] == VALUE
    }
}
