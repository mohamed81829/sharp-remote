package com.mohamed.sharpremote.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

data class TvDevice(val name: String, val host: String)

/** Finds Android TVs on the local network via mDNS (_androidtvremote2._tcp). */
class TvDiscovery(context: Context, private val onFound: (TvDevice) -> Unit) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var listener: NsdManager.DiscoveryListener? = null
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    fun start() {
        stop()
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                synchronized(this@TvDiscovery) { pending.add(serviceInfo) }
                next()
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        listener = l
        try {
            nsd.discoverServices("_androidtvremote2._tcp.", NsdManager.PROTOCOL_DNS_SD, l)
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun next() {
        var info: NsdServiceInfo? = null
        synchronized(this) {
            if (!resolving) {
                info = pending.removeFirstOrNull()
                if (info != null) resolving = true
            }
        }
        val target = info ?: return
        try {
            nsd.resolveService(target, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    done()
                }
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val h = serviceInfo.host?.hostAddress
                    if (h != null && !h.contains(':')) {
                        onFound(TvDevice(serviceInfo.serviceName ?: h, h))
                    }
                    done()
                }
            })
        } catch (e: Exception) {
            done()
        }
    }

    private fun done() {
        synchronized(this) { resolving = false }
        next()
    }

    fun stop() {
        listener?.let {
            try { nsd.stopServiceDiscovery(it) } catch (_: Exception) {}
        }
        listener = null
        synchronized(this) { pending.clear(); resolving = false }
    }
}
