package com.vyro.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Net { ONLINE, WEAK, OFFLINE }

/** حالة الشبكة والخادم الفعلية (مش شاشات وهمية). */
object NetState {
    var net by mutableStateOf(Net.ONLINE)
    var serverDown by mutableStateOf(false)
    private var started = false

    private fun classify(c: NetworkCapabilities?): Net {
        if (c == null) return Net.OFFLINE
        if (!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return Net.OFFLINE
        if (!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return Net.OFFLINE
        val down = c.linkDownstreamBandwidthKbps
        return if (down in 1..1499) Net.WEAK else Net.ONLINE
    }

    fun start(ctx: Context) {
        if (started) return
        started = true
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        net = classify(cm.getNetworkCapabilities(cm.activeNetwork))
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) { net = Net.OFFLINE }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { net = classify(caps) }
        })
    }

    fun onFailure() { serverDown = net != Net.OFFLINE }
    fun onSuccess() { serverDown = false }
}
