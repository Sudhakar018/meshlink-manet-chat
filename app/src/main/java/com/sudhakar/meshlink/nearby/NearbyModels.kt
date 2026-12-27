package com.sudhakar.meshlink.nearby

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Current advertising/discovery state of the local MeshLink node.
 */
enum class DiscoveryStatus(val label: String) {
    IDLE("Idle"),
    ACTIVE("Active")
}

/**
 * Snapshot of the device radios required for Nearby Connections P2P_CLUSTER operation.
 */
data class RadioStatus(
    val isWifiEnabled: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val isBluetoothSupported: Boolean = true
) {
    val areBothRadiosEnabled: Boolean
        get() = isWifiEnabled && isBluetoothEnabled
}

/**
 * Timestamped routing / lifecycle event emitted for the live event log.
 */
data class RoutingEvent(
    val id: Long,
    val timestampMillis: Long,
    val tag: String,
    val message: String
) {
    fun formattedTime(): String {
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return formatter.format(Date(timestampMillis))
    }
}
