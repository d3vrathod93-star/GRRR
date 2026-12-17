package com.dsr.guerilla.nav

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.dsr.guerilla.ble.NavPacket
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

class TripperNavListenerService : NotificationListenerService() {

    companion object {
        private val _navUpdates = MutableSharedFlow<NavPacket>(extraBufferCapacity = 16)
        val navUpdates: SharedFlow<NavPacket> = _navUpdates
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName
        if (pkg != "com.google.android.apps.maps" && pkg != "net.osmand" && pkg != "net.osmand.plus") {
            return
        }
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""
        val combined = "$title $text".lowercase()

        val maneuver = when {
            combined.contains("u-turn") -> "UTURN"
            combined.contains("roundabout") -> "ROUNDABOUT"
            combined.contains("slight left") -> "SLIGHT_LEFT"
            combined.contains("slight right") -> "SLIGHT_RIGHT"
            combined.contains("left") -> "LEFT"
            combined.contains("right") -> "RIGHT"
            combined.contains("arrive") || combined.contains("destination") -> "ARRIVE"
            else -> "STRAIGHT"
        }

        val packet = NavPacket(
            maneuver = maneuver,
            distanceText = title.ifBlank { "On Route" }.take(14),
            instruction = text.ifBlank { "Continue straight" },
            eta = subText.ifBlank { "Live" }
        )
        _navUpdates.tryEmit(packet)
    }
}
