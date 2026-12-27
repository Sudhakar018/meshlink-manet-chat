package com.sudhakar.meshlink.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.sudhakar.meshlink.nearby.DiscoveryStatus
import com.sudhakar.meshlink.nearby.NearbyConnectionsManager
import com.sudhakar.meshlink.nearby.RadioStateMonitor
import com.sudhakar.meshlink.nearby.RadioStatus
import com.sudhakar.meshlink.nearby.RoutingEvent
import com.sudhakar.meshlink.permissions.MeshPermissions
import com.sudhakar.meshlink.permissions.PermissionItemStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates runtime permissions, radio state monitoring, and [NearbyConnectionsManager]
 * across configuration changes.
 */
class MeshLinkViewModel(application: Application) : AndroidViewModel(application) {

    private val nearbyManager = NearbyConnectionsManager(application)
    private val radioMonitor = RadioStateMonitor(application)

    val connectedPeers: StateFlow<Map<String, String>> = nearbyManager.connectedPeers
    val discoveryStatus: StateFlow<DiscoveryStatus> = nearbyManager.discoveryStatus
    val routingEvents: StateFlow<List<RoutingEvent>> = nearbyManager.routingEvents
    val radioStatus: StateFlow<RadioStatus> = radioMonitor.radioStatus

    private val _aliasInput = MutableStateFlow(nearbyManager.getLocalAlias())
    val aliasInput: StateFlow<String> = _aliasInput.asStateFlow()

    private val _permissionStatuses = MutableStateFlow(
        MeshPermissions.getPermissionStatuses(application)
    )
    val permissionStatuses: StateFlow<List<PermissionItemStatus>> =
        _permissionStatuses.asStateFlow()

    private val _hasRequestedPermissionsOnce = MutableStateFlow(false)
    val hasRequestedPermissionsOnce: StateFlow<Boolean> =
        _hasRequestedPermissionsOnce.asStateFlow()

    init {
        radioMonitor.start()
    }

    fun onAliasChanged(value: String) {
        val trimmedToLimit = value.take(24)
        _aliasInput.value = trimmedToLimit
        nearbyManager.setLocalAlias(trimmedToLimit)
    }

    fun markPermissionsRequested() {
        _hasRequestedPermissionsOnce.value = true
    }

    fun refreshPermissions() {
        val context = getApplication<Application>()
        _permissionStatuses.value = MeshPermissions.getPermissionStatuses(context)
    }

    fun refreshRadios() {
        radioMonitor.refresh()
    }

    fun onPermissionsResult() {
        refreshPermissions()
        refreshRadios()
        val missing = MeshPermissions.missingPermissions(getApplication())
        if (missing.isEmpty()) {
            nearbyManager.logExternalEvent("PERMISSIONS", "All required permissions granted")
        } else {
            val labels = missing.joinToString { MeshPermissions.labelFor(it) }
            nearbyManager.logExternalEvent("PERMISSION_DENIED", "Still denied: $labels")
        }
    }

    fun toggleMesh() {
        if (discoveryStatus.value == DiscoveryStatus.ACTIVE) {
            nearbyManager.stopMesh()
            return
        }

        val context = getApplication<Application>()
        refreshPermissions()
        refreshRadios()

        if (!MeshPermissions.hasAllPermissions(context)) {
            nearbyManager.logExternalEvent(
                "PERMISSION_DENIED",
                "Cannot start mesh until all required permissions are granted"
            )
            return
        }

        val currentRadios = radioStatus.value
        if (!currentRadios.areBothRadiosEnabled) {
            val offRadios = buildList {
                if (!currentRadios.isWifiEnabled) add("Wi-Fi")
                if (!currentRadios.isBluetoothEnabled) add("Bluetooth")
            }.joinToString(" and ")
            nearbyManager.logExternalEvent(
                "WARNING",
                "$offRadios is OFF — Nearby Connections may fail to discover peers"
            )
        }

        nearbyManager.setLocalAlias(_aliasInput.value)
        nearbyManager.startMesh()
    }

    fun clearEventLog() {
        nearbyManager.clearEvents()
    }

    override fun onCleared() {
        radioMonitor.stop()
        nearbyManager.release()
        super.onCleared()
    }
}
