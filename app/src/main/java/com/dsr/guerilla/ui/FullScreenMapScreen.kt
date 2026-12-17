package com.dsr.guerilla.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsr.guerilla.ble.BleUiState
import com.dsr.guerilla.sensors.TelemetryState
import com.dsr.guerilla.ui.theme.*
import com.dsr.guerilla.wifi.WifiDirectState
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.*
import kotlinx.coroutines.launch

private const val DARK_COCKPIT_MAP_STYLE = """
[
  {"elementType":"geometry","stylers":[{"color":"#0d1321"}]},
  {"elementType":"labels.text.fill","stylers":[{"color":"#94a3b8"}]},
  {"elementType":"labels.text.stroke","stylers":[{"color":"#070b14"}]},
  {"featureType":"road","elementType":"geometry","stylers":[{"color":"#1e293b"}]},
  {"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#2563eb"}]},
  {"featureType":"water","elementType":"geometry","stylers":[{"color":"#0a192f"}]}
]
"""

@Composable
fun FullScreenMapScreen(
    telemetry: TelemetryState,
    bleState: BleUiState,
    wifiState: WifiDirectState,
    onToggleRecord: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val riderPos = LatLng(telemetry.lastLat, telemetry.lastLon)

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(riderPos, 15.5f)
    }

    var followRider by remember { mutableStateOf(true) }

    LaunchedEffect(riderPos, followRider) {
        if (followRider) {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(riderPos, 16f),
                durationMs = 600
            )
        }
    }

    val mapProperties = remember {
        MapProperties(
            isMyLocationEnabled = false,
            isTrafficEnabled = true,
            mapStyleOptions = MapStyleOptions(DARK_COCKPIT_MAP_STYLE)
        )
    }

    val uiSettings = remember {
        MapUiSettings(
            zoomControlsEnabled = false,
            compassEnabled = true,
            myLocationButtonEnabled = false
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-Screen Google Map
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            properties = mapProperties,
            uiSettings = uiSettings
        ) {
            Marker(
                state = MarkerState(position = riderPos),
                title = "DSRxGuerilla 450",
                snippet = "${telemetry.speedKmh} km/h • Lean ${telemetry.leanAngleDeg}°"
            )

            if (telemetry.routePoints.size >= 2) {
                Polyline(
                    points = telemetry.routePoints,
                    color = CyanAccent,
                    width = 12f
                )
            }
        }

        // Top Floating Tripper Nav & Wi-Fi Direct Status Banner
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NavySurface.copy(alpha = 0.92f))
                    .border(1.dp, CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${bleState.lastNavPacket.maneuver} • ${bleState.lastNavPacket.distanceText}",
                        color = GoldAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = bleState.lastNavPacket.instruction,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                Text(
                    text = if (wifiState.isConnected) "Wi-Fi P2P ON" else "BLE ONLY",
                    color = if (wifiState.isConnected) SuccessGreen else CyanAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Bottom Floating Cockpit Telemetry & Action Bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Speed & Lean Pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(NavySurface.copy(alpha = 0.94f))
                    .border(1.dp, RoyalBlue, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column {
                    Text("${telemetry.speedKmh}", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text("KM/H", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("${telemetry.leanAngleDeg}°", color = GoldAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("LEAN", color = TextSecondary, fontSize = 10.sp)
                }
            }

            // Action FABs
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallFloatingActionButton(
                    onClick = {
                        followRider = true
                        scope.launch {
                            cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(riderPos, 16f))
                        }
                    },
                    containerColor = NavyCard,
                    contentColor = CyanAccent
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Recenter")
                }

                SmallFloatingActionButton(
                    onClick = onToggleRecord,
                    containerColor = if (telemetry.isRecording) AlertRed else CyanAccent,
                    contentColor = if (telemetry.isRecording) Color.White else NavyDeep
                ) {
                    Icon(
                        if (telemetry.isRecording) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = "Record Ride"
                    )
                }

                SmallFloatingActionButton(
                    onClick = {
                        val gmmIntentUri = Uri.parse("google.navigation:q=${telemetry.lastLat},${telemetry.lastLon}&mode=d")
                        val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri).apply {
                            setPackage("com.google.android.apps.maps")
                        }
                        runCatching { context.startActivity(mapIntent) }
                    },
                    containerColor = GoldAccent,
                    contentColor = NavyDeep
                ) {
                    Icon(Icons.Default.Navigation, contentDescription = "Launch Google Maps Nav")
                }
            }
        }
    }
}
