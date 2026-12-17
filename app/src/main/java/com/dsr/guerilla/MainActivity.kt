package com.dsr.guerilla

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.telephony.SmsManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.dsr.guerilla.ble.BleUiState
import com.dsr.guerilla.ble.NavPacket
import com.dsr.guerilla.ble.TripperBleManager
import com.dsr.guerilla.nav.TripperNavListenerService
import com.dsr.guerilla.sensors.RideTelemetryManager
import com.dsr.guerilla.sensors.TelemetryState
import com.dsr.guerilla.ui.FullScreenMapScreen
import com.dsr.guerilla.ui.theme.*
import com.dsr.guerilla.wifi.WifiDirectState
import com.dsr.guerilla.wifi.WifiDirectTripperManager
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var bleManager: TripperBleManager
    private lateinit var wifiManager: WifiDirectTripperManager
    private lateinit var telemetryManager: RideTelemetryManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bleManager = TripperBleManager(this)
        wifiManager = WifiDirectTripperManager(this)
        telemetryManager = RideTelemetryManager(this)

        lifecycleScope.launch {
            TripperNavListenerService.navUpdates.collect { packet ->
                bleManager.sendNavigationPacket(packet)
            }
        }

        setContent {
            DSRxGuerillaTheme {
                DSRxGuerillaApp(bleManager, wifiManager, telemetryManager)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        wifiManager.register()
        telemetryManager.startSensors()
    }

    override fun onPause() {
        super.onPause()
        wifiManager.unregister()
        telemetryManager.stopSensors()
    }

    override fun onDestroy() {
        super.onDestroy()
        bleManager.disconnect()
        wifiManager.disconnect()
    }
}

@Composable
fun DSRxGuerillaApp(
    bleManager: TripperBleManager,
    wifiManager: WifiDirectTripperManager,
    telemetryManager: RideTelemetryManager
) {
    val context = LocalContext.current
    val bleState by bleManager.state.collectAsState()
    val wifiState by wifiManager.state.collectAsState()
    val telemetry by telemetryManager.telemetry.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var emergencyPhone by remember { mutableStateOf("") }

    val permissionsToRequest = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }.toTypedArray()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}

    LaunchedEffect(Unit) {
        permLauncher.launch(permissionsToRequest)
    }

    if (telemetry.crashAlertTriggered) {
        AlertDialog(
            onDismissRequest = { telemetryManager.dismissCrashAlert() },
            containerColor = NavySurface,
            title = { Text("IMPACT DETECTED!", color = AlertRed, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "High G-Force spike (${telemetry.gForce}G) detected. Are you okay?",
                    color = TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = { telemetryManager.dismissCrashAlert() },
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                ) {
                    Text("I'M OKAY", color = NavyDeep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Button(
                    onClick = {
                        if (emergencyPhone.isNotBlank()) {
                            runCatching {
                                val msg = "SOS from DSRxGuerilla! Possible crash at https://maps.google.com/?q=${telemetry.lastLat},${telemetry.lastLon}"
                                SmsManager.getDefault().sendTextMessage(emergencyPhone, null, msg, null, null)
                                Toast.makeText(context, "SOS SMS Sent!", Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(context, "Set Emergency Phone in Safety tab", Toast.LENGTH_SHORT).show()
                        }
                        telemetryManager.dismissCrashAlert()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed)
                ) {
                    Text("SEND SOS", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Scaffold(
        containerColor = NavyDeep,
        topBar = {
            if (selectedTab != 1) { // Hide topBar on Map tab for true full-screen Google Maps
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavySurface)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "DSRxGuerilla",
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "GUERRILLA 450 • TRIPPER DASH",
                            color = GoldAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    val linked = bleState.isConnected || wifiState.isConnected
                    val pillColor = if (linked) SuccessGreen else AlertRed
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(pillColor.copy(alpha = 0.15f))
                            .border(1.dp, pillColor, RoundedCornerShape(50))
                            .clickable { selectedTab = 2 }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(pillColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                wifiState.isConnected -> "WI-FI P2P"
                                bleState.isConnected -> "BLE LINKED"
                                else -> "OFFLINE"
                            },
                            color = pillColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = NavySurface) {
                val items = listOf(
                    Triple("Cockpit", Icons.Default.Speed, 0),
                    Triple("Map", Icons.Default.Map, 1),
                    Triple("Tripper", Icons.Default.WifiTethering, 2),
                    Triple("Garage", Icons.Default.Build, 3),
                    Triple("Safety", Icons.Default.Shield, 4)
                )
                items.forEach { (label, icon, idx) ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CyanAccent,
                            selectedTextColor = CyanAccent,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary,
                            indicatorColor = RoyalBlue.copy(alpha = 0.25f)
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> CockpitScreen(bleState, telemetry, onToggleRecord = { telemetryManager.toggleRecording() })
                1 -> FullScreenMapScreen(
                    telemetry = telemetry,
                    bleState = bleState,
                    wifiState = wifiState,
                    onToggleRecord = { telemetryManager.toggleRecording() }
                )
                2 -> TripperLinkScreen(bleState, bleManager, wifiState, wifiManager)
                3 -> GarageScreen(telemetry)
                4 -> SafetyScreen(
                    telemetryManager = telemetryManager,
                    emergencyPhone = emergencyPhone,
                    onPhoneChange = { emergencyPhone = it }
                )
            }
        }
    }
}

@Composable
fun CockpitScreen(
    bleState: BleUiState,
    telemetry: TelemetryState,
    onToggleRecord: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(210.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val sweep = (telemetry.speedKmh.coerceAtMost(160) / 160f) * 260f
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawArc(
                                color = NavyDeep,
                                startAngle = 140f,
                                sweepAngle = 260f,
                                useCenter = false,
                                style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                brush = Brush.sweepGradient(listOf(CyanAccent, GoldAccent, AlertRed)),
                                startAngle = 140f,
                                sweepAngle = sweep,
                                useCenter = false,
                                style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${telemetry.speedKmh}",
                                fontSize = 56.sp,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )
                            Text(
                                text = "KM/H",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyanAccent
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${bleState.lastNavPacket.maneuver} • ${bleState.lastNavPacket.distanceText}",
                                fontSize = 12.sp,
                                color = GoldAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = bleState.lastNavPacket.instruction,
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryTile("TRIP", String.format("%.2f km", telemetry.tripDistanceKm), CyanAccent, Modifier.weight(1f))
                TelemetryTile("MAX SPD", "${telemetry.maxSpeedKmh} km/h", GoldAccent, Modifier.weight(1f))
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryTile("LEAN ANGLE", "${telemetry.leanAngleDeg}° (Max ${telemetry.maxLeanAngleDeg}°)", CyanAccent, Modifier.weight(1f))
                TelemetryTile("G-FORCE", "${telemetry.gForce} G", GoldAccent, Modifier.weight(1f))
            }
        }

        item {
            Button(
                onClick = onToggleRecord,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (telemetry.isRecording) AlertRed else CyanAccent
                )
            ) {
                Icon(
                    imageVector = if (telemetry.isRecording) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = if (telemetry.isRecording) Color.White else NavyDeep
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (telemetry.isRecording)
                        "STOP RIDE RECORDING (${telemetry.trackPointCount} pts)"
                    else "START RIDE RECORDER (GPX)",
                    color = if (telemetry.isRecording) Color.White else NavyDeep,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun TelemetryTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NavyCard),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(value, color = accent, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
fun TripperLinkScreen(
    bleState: BleUiState,
    bleManager: TripperBleManager,
    wifiState: WifiDirectState,
    wifiManager: WifiDirectTripperManager
) {
    val context = LocalContext.current
    var serviceUuid by remember { mutableStateOf(bleState.activeServiceUuid) }
    var charUuid by remember { mutableStateOf(bleState.activeCharUuid) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Automatic Tripper Wi-Fi Direct Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tripper Wi-Fi Direct", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Auto-Pair", color = TextSecondary, fontSize = 11.sp)
                            Spacer(Modifier.width(6.dp))
                            Switch(
                                checked = wifiState.autoPairEnabled,
                                onCheckedChange = { wifiManager.setAutoPair(it) }
                            )
                        }
                    }
                    Text(wifiState.status, color = if (wifiState.isConnected) SuccessGreen else CyanAccent, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { wifiManager.startDiscovery() },
                            colors = ButtonDefaults.buttonColors(containerColor = GoldAccent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Scan Wi-Fi Direct", color = NavyDeep, fontWeight = FontWeight.Bold)
                        }
                        if (wifiState.isConnected) {
                            OutlinedButton(
                                onClick = { wifiManager.disconnect() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Disconnect", color = AlertRed)
                            }
                        }
                    }
                    if (wifiState.peers.isNotEmpty()) {
                        wifiState.peers.forEach { peer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NavySurface)
                                    .clickable { wifiManager.connectToPeer(peer.address, peer.name) }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        peer.name,
                                        color = if (peer.isTripperMatch) GoldAccent else TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(peer.address, color = TextSecondary, fontSize = 11.sp)
                                }
                                Text("PAIR", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // BLE Bridge Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Tripper Dash BLE Bridge", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(bleState.statusMessage, color = CyanAccent, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { if (bleState.isScanning) bleManager.stopScan() else bleManager.startScan() },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (bleState.isScanning) "Stop Scan" else "Scan BLE", color = NavyDeep, fontWeight = FontWeight.Bold)
                        }
                        if (bleState.isConnected) {
                            OutlinedButton(
                                onClick = { bleManager.disconnect() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Disconnect", color = AlertRed)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Navigation, contentDescription = null, tint = GoldAccent)
                        Spacer(Modifier.width(8.dp))
                        Text("Enable Google Maps Nav Bridge", color = GoldAccent)
                    }
                }
            }
        }

        // Test Maneuver Controls
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Test Turn-by-Turn Packets", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("LEFT", "RIGHT", "UTURN", "ARRIVE").forEach { dir ->
                            AssistChip(
                                onClick = {
                                    bleManager.sendNavigationPacket(
                                        NavPacket(dir, "250 m", "Test $dir turn", "12 min")
                                    )
                                },
                                label = { Text(dir, fontSize = 11.sp, color = CyanAccent) }
                            )
                        }
                    }
                }
            }
        }

        // Custom GATT UUID Config
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("GATT Characteristic Config", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    OutlinedTextField(
                        value = serviceUuid,
                        onValueChange = { serviceUuid = it },
                        label = { Text("Service UUID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = charUuid,
                        onValueChange = { charUuid = it },
                        label = { Text("Write Characteristic UUID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { bleManager.updateUuids(serviceUuid, charUuid) },
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue)
                    ) {
                        Text("Save UUIDs", color = Color.White)
                    }
                }
            }
        }

        // Discovered BLE Devices
        item {
            Text(
                text = "Nearby BLE Devices (${bleState.discoveredDevices.size})",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        items(bleState.discoveredDevices) { dev ->
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { bleManager.connect(dev.address) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = dev.name,
                            color = if (dev.isLikelyTripper) GoldAccent else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(dev.address, color = TextSecondary, fontSize = 12.sp)
                    }
                    Text("${dev.rssi} dBm", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun GarageScreen(telemetry: TelemetryState) {
    var fuelLiters by remember { mutableStateOf("") }
    var fuelCost by remember { mutableStateOf("") }
    var lastMileage by remember { mutableStateOf("29.4 km/L") }

    val serviceItems = remember {
        mutableStateListOf(
            Triple("Chain Clean & Lube", 380, 500),
            Triple("Engine Oil & Filter", 2200, 5000),
            Triple("Brake Pads Inspection", 3100, 6000),
            Triple("Air Filter Clean", 1500, 5000)
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fuel & Mileage Calculator", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Estimated Mileage: $lastMileage", color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fuelLiters,
                            onValueChange = { fuelLiters = it },
                            label = { Text("Liters") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = fuelCost,
                            onValueChange = { fuelCost = it },
                            label = { Text("Cost (₹)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            val l = fuelLiters.toDoubleOrNull() ?: 0.0
                            if (l > 0.0 && telemetry.tripDistanceKm > 0.0) {
                                lastMileage = String.format("%.1f km/L", telemetry.tripDistanceKm / l)
                            } else if (l > 0.0) {
                                lastMileage = "Logged ${l}L (₹$fuelCost)"
                            }
                            fuelLiters = ""
                            fuelCost = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent)
                    ) {
                        Text("Log Refuel", color = NavyDeep, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Text("SERVICE INTERVAL TRACKER", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        items(serviceItems) { (title, doneKm, intervalKm) ->
            val progress = (doneKm.toFloat() / intervalKm.toFloat()).coerceIn(0f, 1f)
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(title, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text("${intervalKm - doneKm} km left", color = GoldAccent, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (progress > 0.8f) AlertRed else CyanAccent,
                        trackColor = NavyDeep
                    )
                }
            }
        }
    }
}

@Composable
fun SafetyScreen(
    telemetryManager: RideTelemetryManager,
    emergencyPhone: String,
    onPhoneChange: (String) -> Unit
) {
    var crashEnabled by remember { mutableStateOf(true) }
    var autoReplyEnabled by remember { mutableStateOf(false) }
    var bloodGroup by remember { mutableStateOf("O+") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Crash Detection & SOS", color = AlertRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("G-Force Impact Monitor", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("Alerts on >4.2G spike & sends GPS SMS", color = TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = crashEnabled,
                            onCheckedChange = {
                                crashEnabled = it
                                telemetryManager.crashDetectionEnabled = it
                            }
                        )
                    }
                    OutlinedTextField(
                        value = emergencyPhone,
                        onValueChange = onPhoneChange,
                        label = { Text("Emergency Contact Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bloodGroup,
                        onValueChange = { bloodGroup = it },
                        label = { Text("Rider Blood Group / Medical ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ride Focus Mode", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text("Minimize distractions while connected to bike", color = TextSecondary, fontSize = 12.sp)
                    }
                    Switch(checked = autoReplyEnabled, onCheckedChange = { autoReplyEnabled = it })
                }
            }
        }
    }
}
