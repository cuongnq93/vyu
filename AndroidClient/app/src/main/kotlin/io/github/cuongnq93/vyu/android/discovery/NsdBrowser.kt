package io.github.cuongnq93.vyu.android.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.protocol.policy.ResolveQueue
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Macs on this network (spec §6): NsdManager browses Vyu's service type and resolves each
 * service for its address, port and TXT record. Android 14 and later keep a resolved service up to
 * date (registerServiceInfoCallback; one that fails to register is tried again when discovery next
 * reports it); before that each is resolved once, one at a time, as resolveService allows, by
 * ResolveQueue's rules (a refused resolve tried again, an unanswered one left behind). Browsing
 * that fails to start is tried again while it is wanted. All bookkeeping runs on one thread of its
 * own, and every callback checks the generation it belongs to.
 *
 * Beside NsdManager, [unicast] asks the network itself every 3 s (UnicastDnsSd): on a network that
 * keeps multicast from this device it is the only way a Mac is found (the Nokia 5.4, 2026-10-26). It
 * runs from [start] to [stop] whatever NsdManager does; a name both find is NSD's row.
 */
class NsdBrowser(context: Context) {
    data class Found(val name: String, val host: InetAddress, val port: Int, val txt: Map<String, String?>)

    private val nsd = context.getSystemService(NsdManager::class.java)
    private val executor = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "vyu-nsd").apply { isDaemon = true } }
    private val _found = MutableStateFlow<List<Found>>(emptyList())
    val found: StateFlow<List<Found>> = _found.asStateFlow()

    /** The type browsed; Vyu check can browse a test host's type instead. Set before [start]. */
    @Volatile var serviceType = SERVICE_TYPE

    // On the executor.
    /** Between [start] and [stop]: a browse that fails to start is tried again. */
    private var wanted = false
    private var listener: NsdManager.DiscoveryListener? = null
    private var generation = 0
    private var startFailures = 0
    private val byName = LinkedHashMap<String, Found>()
    private val watches = HashMap<String, Any>() // Android 14+: NsdManager.ServiceInfoCallback by service name
    private var queue = newQueue() // before Android 14

    /** The rows the unicast query heard, and whether it runs: on the executor. */
    private var unicastFound: List<Found> = emptyList()
    private var unicastRunning = false

    /** Advanced as the unicast query stops and starts: a list it posted before a stop is dropped. */
    @Volatile private var unicastSerial = 0
    private val unicast = UnicastDnsSd(context, { serviceType }) { list ->
        val serial = unicastSerial
        executor.execute {
            if (serial == unicastSerial) {
                unicastFound = list
                publish()
            }
        }
    }

    fun start() = executor.execute {
        wanted = true
        if (listener == null) begin()
        startUnicast()
    }

    fun stop() = executor.execute {
        wanted = false
        end()
        stopUnicast()
    }

    private fun begin() {
        generation++
        val gen = generation
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                Log.i(TAG, "nsd: browsing $serviceType")
                executor.execute { if (generation == gen) startFailures = 0 }
            }

            override fun onDiscoveryStopped(serviceType: String) {}

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "nsd: browsing failed ($errorCode)")
                executor.execute { if (generation == gen) startFailed(gen) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

            override fun onServiceFound(info: NsdServiceInfo) {
                executor.execute { if (generation == gen) found(info, gen) }
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                executor.execute { if (generation == gen) lost(info.serviceName) }
            }
        }
        listener = l
        nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, l)
    }

    /** NsdManager has let go of the listener; while the browser is wanted, it browses again after a back-off. */
    private fun startFailed(gen: Int) {
        listener = null
        if (!wanted) return
        val wait = START_RETRY_MS[minOf(startFailures, START_RETRY_MS.size - 1)]
        startFailures++
        Log.i(TAG, "nsd: browsing again in ${wait / 1000} s")
        executor.schedule(Runnable { if (wanted && listener == null && generation == gen) begin() }, wait, TimeUnit.MILLISECONDS)
    }

    private fun end() {
        val l = listener ?: return
        listener = null
        generation++
        try {
            nsd.stopServiceDiscovery(l)
        } catch (e: IllegalArgumentException) {
        }
        if (Build.VERSION.SDK_INT >= 34) for (w in watches.values) Api34.unwatch(nsd, w)
        watches.clear()
        // A resolve still in flight cannot be cancelled before Android 14: the next generation's are refused until it answers, and retried.
        queue = newQueue()
        byName.clear()
        publish()
    }

    private fun startUnicast() {
        if (unicastRunning) return
        unicastRunning = true
        unicastSerial++
        unicast.start()
    }

    private fun stopUnicast() {
        if (!unicastRunning) return
        unicastRunning = false
        // No list comes once stop() has returned; one posted before it carries the old serial.
        unicast.stop()
        unicastSerial++
        unicastFound = emptyList()
        publish()
    }

    private fun found(info: NsdServiceInfo, gen: Int) {
        if (Build.VERSION.SDK_INT >= 34) {
            Api34.watch(this, info, gen)
        } else {
            act(queue.found(info), gen)
        }
    }

    /** Before Android 14: what the queue says to do, for generation [gen]. */
    private fun act(actions: List<ResolveQueue.Action<NsdServiceInfo>>, gen: Int) {
        for (a in actions) when (a) {
            is ResolveQueue.Action.Resolve -> resolve(a.item, a.serial, gen)
            is ResolveQueue.Action.Retry -> executor.schedule(
                Runnable { if (generation == gen) act(queue.retryDue(a.name, a.token), gen) },
                a.delayMs,
                TimeUnit.MILLISECONDS,
            )
            is ResolveQueue.Action.GaveUp -> Log.i(TAG, "nsd: gave up resolving ${a.name} until it is found again")
        }
    }

    @Suppress("DEPRECATION")
    private fun resolve(info: NsdServiceInfo, serial: Int, gen: Int) {
        val name = info.serviceName
        executor.schedule(Runnable {
            if (generation == gen && queue.inFlight(serial) != null) {
                Log.i(TAG, "nsd: no answer resolving $name in ${ResolveQueue.WATCHDOG_MS / 1000} s; moving on")
                act(queue.watchdog(serial), gen)
            }
        }, ResolveQueue.WATCHDOG_MS, TimeUnit.MILLISECONDS)
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onServiceResolved(resolvedInfo: NsdServiceInfo) = executor.execute {
                if (generation != gen) return@execute
                // A late answer (the watchdog moved on) still counts, unless the service has gone since.
                if (queue.isPresent(name)) resolved(resolvedInfo, listOfNotNull(resolvedInfo.host))
                act(queue.resolved(serial, name), gen)
            }

            override fun onResolveFailed(failedInfo: NsdServiceInfo, errorCode: Int) = executor.execute {
                if (generation != gen) return@execute
                Log.i(TAG, "nsd: could not resolve $name ($errorCode)")
                act(queue.failed(serial, errorCode), gen)
            }
        })
    }

    private fun resolved(info: NsdServiceInfo, hosts: List<InetAddress>) {
        val host = hosts.firstOrNull { it is Inet4Address } ?: hosts.firstOrNull() ?: return
        val txt = info.attributes.mapValues { (_, v) -> v?.toString(Charsets.UTF_8) }
        val f = Found(info.serviceName, host, info.port, txt)
        if (byName[f.name] == f) return
        byName[f.name] = f
        Log.i(TAG, "nsd: found ${f.name} at ${f.host.hostAddress}:${f.port}")
        publish()
    }

    private fun lost(name: String) {
        queue.lost(name)
        if (Build.VERSION.SDK_INT >= 34) watches.remove(name)?.let { Api34.unwatch(nsd, it) }
        if (byName.remove(name) != null) {
            Log.i(TAG, "nsd: lost $name")
            publish()
        }
    }

    private fun publish() {
        // NSD's row wins for a name both found: the system resolved it and keeps it up to date.
        _found.value = byName.values.toList() + unicastFound.filter { it.name !in byName }
    }

    @RequiresApi(34)
    private object Api34 {
        fun watch(b: NsdBrowser, info: NsdServiceInfo, gen: Int) {
            if (b.watches.containsKey(info.serviceName)) return
            val callback = object : NsdManager.ServiceInfoCallback {
                // These run on b.executor, as registered.
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    Log.i(TAG, "nsd: could not watch ${info.serviceName} ($errorCode)")
                    // Forgotten, so the next onServiceFound watches it again.
                    if (b.generation == gen && b.watches[info.serviceName] === this) b.watches.remove(info.serviceName)
                }

                override fun onServiceUpdated(updated: NsdServiceInfo) {
                    if (b.generation == gen) b.resolved(updated, updated.hostAddresses)
                }

                override fun onServiceLost() {
                    if (b.generation == gen) b.lost(info.serviceName)
                }

                override fun onServiceInfoCallbackUnregistered() {}
            }
            b.watches[info.serviceName] = callback
            b.nsd.registerServiceInfoCallback(info, b.executor, callback)
        }

        fun unwatch(nsd: NsdManager, callback: Any) {
            try {
                nsd.unregisterServiceInfoCallback(callback as NsdManager.ServiceInfoCallback)
            } catch (e: IllegalArgumentException) {
            }
        }
    }

    companion object {
        const val SERVICE_TYPE = "_vyu._tcp"

        /** Browsing that failed to start begins again after these, the last repeated. */
        private val START_RETRY_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L)

        private fun newQueue() = ResolveQueue<NsdServiceInfo> { it.serviceName }
    }
}
