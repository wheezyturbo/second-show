package app.secondshow.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Computers on this Wi-Fi that say they share folders. Looks only while someone watches the list. */
@Suppress("DEPRECATION")
fun nearby(context: Context): Flow<List<Spot>> = callbackFlow {
    val manager = context.getSystemService(NsdManager::class.java)
    val found = LinkedHashMap<String, Spot>()
    val waiting = ArrayDeque<Pair<NsdServiceInfo, Kind>>()
    var busy = false

    fun resolve() {
        if (busy) return
        val (info, kind) = waiting.removeFirstOrNull() ?: return
        busy = true
        // Older phones can only ask about one at a time.
        manager.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(i: NsdServiceInfo, code: Int) { synchronized(found) { busy = false; resolve() } }
            override fun onServiceResolved(i: NsdServiceInfo) {
                synchronized(found) {
                    busy = false
                    val host = i.host?.hostAddress?.substringBefore('%')
                    if (host != null && ':' !in host) {
                        found[kind.name + host] = Spot(id = kind.name + host, kind = kind, name = i.serviceName, host = host, port = i.port.takeIf { it != kind.port } ?: 0)
                        trySend(found.values.toList())
                    }
                    resolve()
                }
            }
        })
    }

    val lookers = listOf("_smb._tcp" to Kind.Smb, "_ftp._tcp" to Kind.Ftp, "_webdav._tcp" to Kind.Dav).map { (type, kind) ->
        object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(t: String, code: Int) = Unit
            override fun onStopDiscoveryFailed(t: String, code: Int) = Unit
            override fun onDiscoveryStarted(t: String) = Unit
            override fun onDiscoveryStopped(t: String) = Unit
            override fun onServiceLost(i: NsdServiceInfo) = Unit
            override fun onServiceFound(i: NsdServiceInfo) { synchronized(found) { waiting += i to kind; resolve() } }
        }.also { runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, it) } }
    }
    awaitClose { lookers.forEach { runCatching { manager.stopServiceDiscovery(it) } } }
}
