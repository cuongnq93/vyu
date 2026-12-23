package io.github.cuongnq93.vyu.protocol.policy

/**
 * The services to resolve before Android 14 (spec §6), keyed by service name. NsdService there
 * resolves one service at a time for each app, refuses a second with FAILURE_ALREADY_ACTIVE (3),
 * cannot cancel a resolve, and may never answer one for a service that went away; so a refused
 * resolve is tried again [RETRY_MS] later, a resolve that has not answered in [WATCHDOG_MS] is left
 * for the next service and tried again the same way, and after the last retry a service waits until
 * discovery reports it again. Not thread-safe: the browser's one thread drives it. [T] is the
 * platform's service record, [nameOf] its name.
 */
class ResolveQueue<T>(private val nameOf: (T) -> String) {
    sealed interface Action<out T> {
        /** Resolve [item] now, and call [watchdog] with [serial] [WATCHDOG_MS] later. */
        data class Resolve<T>(val item: T, val serial: Int) : Action<T>

        /** Call [retryDue] with [name] and [token] [delayMs] from now. */
        data class Retry(val name: String, val token: Int, val delayMs: Long) : Action<Nothing>

        /** [name] waits until discovery reports it again. */
        data class GaveUp(val name: String) : Action<Nothing>
    }

    private class Retrying(val count: Int, val token: Int)

    /** The services discovery reports now (found, not lost), with the latest record of each. */
    private val present = HashMap<String, T>()
    private val waiting = ArrayDeque<String>()
    private var inFlight: String? = null
    private var inFlightSerial = 0
    private var serials = 0
    private var tokens = 0
    private val retrying = HashMap<String, Retrying>()

    fun isPresent(name: String): Boolean = name in present

    /** The service a resolve [serial] is for, while it is the one in flight. */
    fun inFlight(serial: Int): String? = inFlight?.takeIf { inFlightSerial == serial }

    /** Discovery reported [item]: resolved (again) in turn, its retries forgotten. */
    fun found(item: T): List<Action<T>> {
        val name = nameOf(item)
        present[name] = item
        retrying.remove(name)
        return enqueue(name)
    }

    fun lost(name: String) {
        present.remove(name)
        retrying.remove(name)
        waiting.remove(name)
    }

    /** Resolve [serial] answered for [name]: a late answer (the watchdog moved on) counts too, but moves nothing. */
    fun resolved(serial: Int, name: String): List<Action<T>> {
        retrying.remove(name)
        if (inFlight(serial) == null) return emptyList()
        inFlight = null
        return next()
    }

    /** Resolve [serial] failed: refused while another resolve holds the slot ([ALREADY_ACTIVE]) is tried again; any other failure waits for discovery. */
    fun failed(serial: Int, errorCode: Int): List<Action<T>> {
        val name = inFlight(serial) ?: return emptyList()
        inFlight = null
        val retry = if (errorCode == ALREADY_ACTIVE) retry(name) else emptyList()
        return retry + next()
    }

    /** [WATCHDOG_MS] after resolve [serial] began: if it is still in flight, the queue moves on and the service is tried again. */
    fun watchdog(serial: Int): List<Action<T>> {
        val name = inFlight(serial) ?: return emptyList()
        inFlight = null
        return retry(name) + next()
    }

    /** A [Action.Retry]'s time came: the service queues again, unless it was found, resolved or lost since. */
    fun retryDue(name: String, token: Int): List<Action<T>> {
        if (retrying[name]?.token != token || name !in present) return emptyList()
        return enqueue(name)
    }

    private fun enqueue(name: String): List<Action<T>> {
        if (inFlight != name && name !in waiting) waiting.addLast(name)
        return next()
    }

    private fun retry(name: String): List<Action<T>> {
        if (name !in present) return emptyList()
        val count = retrying[name]?.count ?: 0
        if (count >= RETRY_MS.size) return listOf(Action.GaveUp(name))
        val token = ++tokens
        retrying[name] = Retrying(count + 1, token)
        return listOf(Action.Retry(name, token, RETRY_MS[count]))
    }

    private fun next(): List<Action<T>> {
        if (inFlight != null) return emptyList()
        while (true) {
            val name = waiting.removeFirstOrNull() ?: return emptyList()
            val item = present[name] ?: continue
            inFlight = name
            inFlightSerial = ++serials
            return listOf(Action.Resolve(item, inFlightSerial))
        }
    }

    companion object {
        /** NsdManager.FAILURE_ALREADY_ACTIVE (the app's NsdConstantsTest holds it to Android's). */
        const val ALREADY_ACTIVE = 3

        /** A refused or unanswered resolve is tried again this long after each failure, then not until discovery reports the service again. */
        val RETRY_MS: List<Long> = listOf(1_000L, 2_000L, 4_000L)

        /** How long a resolve may go unanswered before the queue moves on. */
        const val WATCHDOG_MS = 10_000L
    }
}
