package app.notetaking.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the connection can cost money: mobile data, and a Wi-Fi that Android calls metered, such as a hotspot (DATA3-1). */
class Wifi(context: Context) {
    val metered = MutableStateFlow(false)
    init {
        val c = context.getSystemService(ConnectivityManager::class.java)
        c.activeNetwork?.let(c::getNetworkCapabilities)?.let(::look)
        // Without any network it stays as it was: nothing moves then anyway, and nobody has to be asked.
        c.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() { override fun onCapabilitiesChanged(n: Network, k: NetworkCapabilities) = look(k) })
    }
    private fun look(k: NetworkCapabilities) { metered.value = !k.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && !k.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED) }
}
