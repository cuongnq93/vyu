package app.sill.android.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import app.sill.android.TAG
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Macs on this network (spec §6): NsdManager browses Sill's service type and resolves each
 * service for its address, port and TXT record. Android 14 and later keep a resolved service up to
 * date (registerServiceInfoCallback); before that each is resolved once, one at a time, as
 * resolveService allows. All bookkeeping runs on one thread of its own.
 */
class NsdBrowser(context: Context) {
    data class Found(val name: String, val host: InetAddress, val port: Int, val txt: Map<String, String?>)

    private val nsd = context.getSystemService(NsdManager::class.java)
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "sill-nsd").apply { isDaemon = true } }
    private val _found = MutableStateFlow<List<Found>>(emptyList())
    val found: StateFlow<List<Found>> = _found.asStateFlow()

    /** The type browsed; Sill check can browse a test host's type instead. Set before [start]. */
    @Volatile var serviceType = SERVICE_TYPE

    // On the executor.
    private var listener: NsdManager.DiscoveryListener? = null
    private var generation = 0
    private val byName = LinkedHashMap<String, Found>()
    private val watches = HashMap<String, Any>() // Android 14+: NsdManager.ServiceInfoCallback by service name
    private val toResolve = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    fun start() = executor.execute { if (listener == null) begin() }

    fun stop() = executor.execute { end() }

    private fun begin() {
        generation++
        val gen = generation
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                Log.i(TAG, "nsd: browsing $serviceType")
            }

            override fun onDiscoveryStopped(serviceType: String) {}

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "nsd: browsing failed ($errorCode)")
                executor.execute { if (generation == gen) listener = null }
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
        toResolve.clear()
        resolving = false
        byName.clear()
        publish()
    }

    private fun found(info: NsdServiceInfo, gen: Int) {
        if (Build.VERSION.SDK_INT >= 34) {
            Api34.watch(this, info, gen)
        } else {
            toResolve.addLast(info)
            resolveNext(gen)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext(gen: Int) {
        if (resolving) return
        val info = toResolve.removeFirstOrNull() ?: return
        resolving = true
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onServiceResolved(resolvedInfo: NsdServiceInfo) = executor.execute {
                if (generation != gen) return@execute
                resolving = false
                resolved(resolvedInfo, listOfNotNull(resolvedInfo.host))
                resolveNext(gen)
            }

            override fun onResolveFailed(failedInfo: NsdServiceInfo, errorCode: Int) = executor.execute {
                if (generation != gen) return@execute
                resolving = false
                Log.i(TAG, "nsd: could not resolve ${failedInfo.serviceName} ($errorCode)")
                resolveNext(gen)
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
        toResolve.removeAll { it.serviceName == name }
        if (Build.VERSION.SDK_INT >= 34) watches.remove(name)?.let { Api34.unwatch(nsd, it) }
        if (byName.remove(name) != null) {
            Log.i(TAG, "nsd: lost $name")
            publish()
        }
    }

    private fun publish() {
        _found.value = byName.values.toList()
    }

    @RequiresApi(34)
    private object Api34 {
        fun watch(b: NsdBrowser, info: NsdServiceInfo, gen: Int) {
            if (b.watches.containsKey(info.serviceName)) return
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    Log.i(TAG, "nsd: could not watch ${info.serviceName} ($errorCode)")
                }

                // These run on b.executor, as registered.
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
        const val SERVICE_TYPE = "_sill._tcp"
    }
}
