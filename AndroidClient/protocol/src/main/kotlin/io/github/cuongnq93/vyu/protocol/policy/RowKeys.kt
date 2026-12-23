package io.github.cuongnq93.vyu.protocol.policy

/** What a connect-screen row key names. */
sealed interface RowKey {
    /** A Mac the network lists, by its Bonjour service name. */
    data class Lan(val serviceName: String) : RowKey

    /** A saved Mac's Remote row. */
    data class Remote(val macID: String) : RowKey
}

/**
 * Row keys are prefixed by what they are, so a Bonjour service named "remote:‹macID›" cannot act as a
 * saved Mac's Remote row.
 */
object RowKeys {
    private const val LAN = "lan:"
    private const val REMOTE = "remote:"

    fun lan(serviceName: String): String = LAN + serviceName
    fun remote(macID: String): String = REMOTE + macID

    /** Null for a key that is neither. */
    fun parse(key: String): RowKey? = when {
        key.startsWith(LAN) -> RowKey.Lan(key.removePrefix(LAN))
        key.startsWith(REMOTE) -> RowKey.Remote(key.removePrefix(REMOTE))
        else -> null
    }
}
