package io.github.mario2712.dropcrate.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Ordnet Netzwerk-Fähigkeiten einer [NetworkClass] zu (reine Logik, testbar). */
object NetworkClassifier {
    fun classify(connected: Boolean, wifi: Boolean, cellular: Boolean, notMetered: Boolean, notRoaming: Boolean): NetworkClass = when {
        !connected -> NetworkClass.OFFLINE
        cellular && !notRoaming -> NetworkClass.ROAMING
        cellular -> NetworkClass.MOBILE
        wifi && !notMetered -> NetworkClass.METERED_WIFI
        else -> NetworkClass.WIFI // WLAN, Ethernet, VPN über WLAN …
    }
}

/**
 * Beobachtet die aktive Verbindung (SRC-03) und wertet sie mit Netzwerk-Matrix, Quellenmodus und
 * Hotspot-Zustimmung zu [NetPermissions] aus. Roaming wird über NET_CAPABILITY_NOT_ROAMING erkannt.
 */
class NetworkMonitor(context: Context, settings: NetworkSettings) {

    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _network = MutableStateFlow(current())
    val network: StateFlow<NetworkClass> = _network.asStateFlow()

    /** Zustimmung zum Streamen über Hotspot – gilt bis zum nächsten Netzwechsel. */
    private val _streamConfirmed = MutableStateFlow(false)

    val permissions: StateFlow<NetPermissions> = combine(_network, settings.policy, settings.sourceMode, _streamConfirmed) { n, p, m, c ->
        NetPermissions.evaluate(n, p, m, c)
    }.stateIn(scope, SharingStarted.Eagerly, NetPermissions.evaluate(_network.value, NetworkPolicy.DEFAULT, SourceMode.LOCAL_AND_DROPBOX, false))

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = update(classify(caps))
            override fun onLost(network: Network) = update(current())
            override fun onAvailable(network: Network) = update(current())
        })
    }

    /** Die Wiedergabe wartet auf eine Zustimmung zum Streamen (Hotspot) – die Oberfläche zeigt dann eine Rückfrage. */
    private val _confirmationRequested = MutableStateFlow(false)
    val confirmationRequested: StateFlow<Boolean> = _confirmationRequested.asStateFlow()

    fun requestStreamConfirmation() { _confirmationRequested.value = true }
    fun dismissConfirmation() { _confirmationRequested.value = false }

    fun confirmStreaming() {
        _streamConfirmed.value = true
        _confirmationRequested.value = false
    }

    private fun update(n: NetworkClass) {
        if (n != _network.value) {
            _streamConfirmed.value = false
            _confirmationRequested.value = false
            _network.value = n
        }
    }

    private fun current(): NetworkClass {
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return NetworkClass.OFFLINE
        return classify(caps)
    }

    private fun classify(caps: NetworkCapabilities): NetworkClass = NetworkClassifier.classify(
        connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
        wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
        cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        notMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED),
        notRoaming = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING),
    )
}
