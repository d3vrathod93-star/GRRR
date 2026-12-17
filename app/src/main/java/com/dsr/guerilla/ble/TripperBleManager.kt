package com.dsr.guerilla.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

data class ScannedDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val isLikelyTripper: Boolean
)

data class NavPacket(
    val maneuver: String = "STRAIGHT",
    val distanceText: String = "0 m",
    val instruction: String = "Ready for Navigation",
    val eta: String = "--:--"
)

data class BleUiState(
    val isScanning: Boolean = false,
    val isConnected: Boolean = false,
    val connectedDeviceName: String? = null,
    val connectedAddress: String? = null,
    val rssi: Int = 0,
    val statusMessage: String = "Disconnected",
    val discoveredDevices: List<ScannedDevice> = emptyList(),
    val discoveredServices: List<String> = emptyList(),
    val activeServiceUuid: String = "0000ffe0-0000-1000-8000-00805f9b34fb",
    val activeCharUuid: String = "0000ffe1-0000-1000-8000-00805f9b34fb",
    val lastNavPacket: NavPacket = NavPacket()
)

class TripperBleManager(private val context: Context) {

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager.adapter
    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null

    private val _state = MutableStateFlow(BleUiState())
    val state: StateFlow<BleUiState> = _state

    private val foundMap = LinkedHashMap<String, ScannedDevice>()

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = device.name ?: result.scanRecord?.deviceName ?: "Unknown BLE"
            val addr = device.address
            val lower = name.lowercase()
            val likely = lower.contains("tripper") || lower.contains("royal") ||
                    lower.contains("enfield") || lower.contains("guerrilla") || lower.contains("re_")

            foundMap[addr] = ScannedDevice(name, addr, result.rssi, likely)
            val sorted = foundMap.values.sortedWith(
                compareByDescending<ScannedDevice> { it.isLikelyTripper }
                    .thenByDescending { it.rssi }
            )
            _state.value = _state.value.copy(discoveredDevices = sorted)
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null || adapter?.isEnabled != true) {
            _state.value = _state.value.copy(statusMessage = "Enable Bluetooth first")
            return
        }
        foundMap.clear()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanner.startScan(null, settings, scanCallback)
        _state.value = _state.value.copy(isScanning = true, statusMessage = "Scanning for Tripper Dash...")
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        _state.value = _state.value.copy(isScanning = false)
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        stopScan()
        val device = adapter?.getRemoteDevice(address) ?: return
        _state.value = _state.value.copy(statusMessage = "Connecting to ${device.name ?: address}...")
        gatt?.close()
        gatt = device.connectGatt(context, true, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    _state.value = _state.value.copy(
                        isConnected = true,
                        connectedDeviceName = g.device.name ?: "Tripper Dash",
                        connectedAddress = g.device.address,
                        statusMessage = "Connected — Discovering GATT..."
                    )
                    g.discoverServices()
                    g.readRemoteRssi()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    writeCharacteristic = null
                    _state.value = _state.value.copy(
                        isConnected = false,
                        connectedDeviceName = null,
                        connectedAddress = null,
                        statusMessage = "Disconnected"
                    )
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val serviceList = mutableListOf<String>()
                var foundChar: BluetoothGattCharacteristic? = null
                val targetCharUuid = runCatching { UUID.fromString(_state.value.activeCharUuid) }.getOrNull()

                for (svc in g.services) {
                    serviceList.add(svc.uuid.toString())
                    for (ch in svc.characteristics) {
                        val props = ch.properties
                        val writable = (props and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) ||
                                (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                        if (ch.uuid == targetCharUuid || (foundChar == null && writable)) {
                            foundChar = ch
                        }
                    }
                }
                writeCharacteristic = foundChar
                _state.value = _state.value.copy(
                    discoveredServices = serviceList,
                    statusMessage = if (foundChar != null)
                        "Tripper Ready (${serviceList.size} services)"
                    else "Connected (No writable GATT char)"
                )
            }

            override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
                _state.value = _state.value.copy(rssi = rssi)
            }
        }, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        writeCharacteristic = null
        _state.value = _state.value.copy(
            isConnected = false,
            connectedDeviceName = null,
            connectedAddress = null,
            statusMessage = "Disconnected"
        )
    }

    fun updateUuids(serviceUuid: String, charUuid: String) {
        _state.value = _state.value.copy(
            activeServiceUuid = serviceUuid.trim(),
            activeCharUuid = charUuid.trim()
        )
    }

    @SuppressLint("MissingPermission")
    fun sendNavigationPacket(packet: NavPacket) {
        _state.value = _state.value.copy(lastNavPacket = packet)
        val ch = writeCharacteristic ?: return
        val g = gatt ?: return

        val maneuverCode: Byte = when (packet.maneuver.uppercase()) {
            "LEFT" -> 0x01
            "RIGHT" -> 0x02
            "SLIGHT_LEFT" -> 0x03
            "SLIGHT_RIGHT" -> 0x04
            "UTURN" -> 0x05
            "ROUNDABOUT" -> 0x06
            "ARRIVE" -> 0x07
            else -> 0x00
        }
        val payloadStr = "${packet.distanceText}|${packet.instruction.take(24)}|${packet.eta}"
        val bytes = byteArrayOf(0x54, 0x42, maneuverCode) + payloadStr.toByteArray(Charsets.UTF_8)
        ch.value = bytes
        g.writeCharacteristic(ch)
    }
}
