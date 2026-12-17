package com.dsr.guerilla.wifi

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class WifiPeerInfo(
    val name: String,
    val address: String,
    val isTripperMatch: Boolean
)

data class WifiDirectState(
    val isWifiP2pEnabled: Boolean = false,
    val isDiscovering: Boolean = false,
    val autoPairEnabled: Boolean = true,
    val isConnected: Boolean = false,
    val groupOwnerIp: String? = null,
    val connectedPeerName: String? = null,
    val status: String = "Wi-Fi Direct Idle",
    val peers: List<WifiPeerInfo> = emptyList()
)

class WifiDirectTripperManager(private val context: Context) {

    private val manager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? =
        manager?.initialize(context, context.mainLooper, null)

    private val _state = MutableStateFlow(WifiDirectState())
    val state: StateFlow<WifiDirectState> = _state

    private var isConnecting = false

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val p2pState = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    val enabled = p2pState == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    _state.value = _state.value.copy(
                        isWifiP2pEnabled = enabled,
                        status = if (enabled) "Wi-Fi Direct Ready" else "Turn on Wi-Fi for Tripper Dash"
                    )
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    val ch = channel ?: return
                    manager?.requestPeers(ch) { peerList ->
                        val mapped = peerList.deviceList.map { dev ->
                            val lower = dev.deviceName.lowercase()
                            val isMatch = lower.contains("tripper") ||
                                    lower.contains("royal") ||
                                    lower.contains("enfield") ||
                                    lower.contains("guerrilla") ||
                                    lower.contains("re_")
                            WifiPeerInfo(dev.deviceName, dev.deviceAddress, isMatch)
                        }.sortedByDescending { it.isTripperMatch }

                        _state.value = _state.value.copy(peers = mapped)

                        // Automatic Tripper Wi-Fi Direct Pairing
                        if (_state.value.autoPairEnabled && !_state.value.isConnected && !isConnecting) {
                            val target = mapped.firstOrNull { it.isTripperMatch }
                            if (target != null) {
                                connectToPeer(target.address, target.name)
                            }
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val ch = channel ?: return
                    @Suppress("DEPRECATION")
                    val networkInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                    if (networkInfo?.isConnected == true) {
                        manager?.requestConnectionInfo(ch) { info ->
                            isConnecting = false
                            val ip = info.groupOwnerAddress?.hostAddress
                            _state.value = _state.value.copy(
                                isConnected = true,
                                groupOwnerIp = ip,
                                status = "Wi-Fi Direct Paired (Host: ${ip ?: "Ready"})"
                            )
                        }
                    } else {
                        isConnecting = false
                        _state.value = _state.value.copy(
                            isConnected = false,
                            groupOwnerIp = null,
                            connectedPeerName = null,
                            status = "Wi-Fi Direct Disconnected"
                        )
                    }
                }
            }
        }
    }

    fun register() {
        runCatching { context.registerReceiver(receiver, intentFilter) }
    }

    fun unregister() {
        runCatching { context.unregisterReceiver(receiver) }
    }

    fun setAutoPair(enabled: Boolean) {
        _state.value = _state.value.copy(autoPairEnabled = enabled)
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        val ch = channel ?: return
        manager?.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.value = _state.value.copy(
                    isDiscovering = true,
                    status = "Discovering Tripper Wi-Fi Direct..."
                )
            }

            override fun onFailure(reason: Int) {
                _state.value = _state.value.copy(
                    isDiscovering = false,
                    status = "Wi-Fi Direct Discovery failed (code $reason)"
                )
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(deviceAddress: String, deviceName: String) {
        val ch = channel ?: return
        isConnecting = true
        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0 // Let Tripper Dash act as Group Owner if preferred
        }
        _state.value = _state.value.copy(
            connectedPeerName = deviceName,
            status = "Auto-Pairing Wi-Fi Direct with $deviceName..."
        )
        manager?.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.value = _state.value.copy(
                    status = "Pairing request sent to $deviceName"
                )
            }

            override fun onFailure(reason: Int) {
                isConnecting = false
                _state.value = _state.value.copy(
                    status = "Wi-Fi Direct Connect failed (code $reason)"
                )
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        val ch = channel ?: return
        manager?.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                isConnecting = false
                _state.value = _state.value.copy(
                    isConnected = false,
                    groupOwnerIp = null,
                    connectedPeerName = null,
                    status = "Wi-Fi Direct Disconnected"
                )
            }

            override fun onFailure(reason: Int) {
                isConnecting = false
            }
        })
    }
}
