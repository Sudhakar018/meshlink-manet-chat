package com.sudhakar.meshlink.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Snapshot of the runtime permission requirement state for the current Android version.
 */
data class PermissionItemStatus(
    val permission: String,
    val label: String,
    val reason: String,
    val isGranted: Boolean
)

/**
 * Centralizes Android version-specific runtime permissions required by Nearby Connections.
 */
object MeshPermissions {

    /**
     * Returns the runtime permissions required for Nearby Connections on the current API level.
     *
     * - Android 13+ (API 33+): Bluetooth runtime permissions + NEARBY_WIFI_DEVICES (neverForLocation)
     * - Android 12–12L (API 31–32): Bluetooth runtime permissions + ACCESS_FINE_LOCATION
     * - Android 8–11 (API 26–30): ACCESS_FINE_LOCATION
     */
    fun requiredRuntimePermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    /**
     * Evaluates granted/denied status for every required permission.
     */
    fun getPermissionStatuses(context: Context): List<PermissionItemStatus> =
        requiredRuntimePermissions().map { permission ->
            val granted = ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
            PermissionItemStatus(
                permission = permission,
                label = labelFor(permission),
                reason = reasonFor(permission),
                isGranted = granted
            )
        }

    /**
     * Returns the subset of required permissions that have not yet been granted.
     */
    fun missingPermissions(context: Context): List<String> =
        requiredRuntimePermissions().filter { permission ->
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) != PackageManager.PERMISSION_GRANTED
        }

    /**
     * True when every required runtime permission for this Android version is granted.
     */
    fun hasAllPermissions(context: Context): Boolean = missingPermissions(context).isEmpty()

    /**
     * Human-readable name for displaying permission status clearly to the user.
     */
    fun labelFor(permission: String): String = when (permission) {
        Manifest.permission.BLUETOOTH_SCAN -> "Bluetooth Scan"
        Manifest.permission.BLUETOOTH_ADVERTISE -> "Bluetooth Advertise"
        Manifest.permission.BLUETOOTH_CONNECT -> "Bluetooth Connect"
        Manifest.permission.NEARBY_WIFI_DEVICES -> "Nearby Wi-Fi Devices"
        Manifest.permission.ACCESS_FINE_LOCATION -> "Precise Location"
        else -> permission.substringAfterLast('.')
    }

    /**
     * Short explanation of why MeshLink needs this permission.
     */
    fun reasonFor(permission: String): String = when (permission) {
        Manifest.permission.BLUETOOTH_SCAN -> "Discover nearby MeshLink nodes over Bluetooth"
        Manifest.permission.BLUETOOTH_ADVERTISE -> "Allow nearby peers to find this device"
        Manifest.permission.BLUETOOTH_CONNECT -> "Accept and maintain links with nearby peers"
        Manifest.permission.NEARBY_WIFI_DEVICES -> "Upgrade mesh links over local Wi-Fi without location access"
        Manifest.permission.ACCESS_FINE_LOCATION -> "Required by Android 12L and older for peer discovery"
        else -> "Required for offline peer-to-peer mesh networking"
    }

    /**
     * Opens this app's system settings page so the user can manually grant denied permissions.
     */
    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
