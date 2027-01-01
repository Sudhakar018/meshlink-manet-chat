package com.sudhakar.meshlink.ui

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sudhakar.meshlink.data.ChatMessageEntity
import com.sudhakar.meshlink.data.MeshDatabase
import com.sudhakar.meshlink.data.MeshRepository
import com.sudhakar.meshlink.nearby.DiscoveryStatus
import com.sudhakar.meshlink.nearby.NearbyConnectionsManager
import com.sudhakar.meshlink.nearby.RadioStateMonitor
import com.sudhakar.meshlink.nearby.RadioStatus
import com.sudhakar.meshlink.nearby.RoutingEvent
import com.sudhakar.meshlink.permissions.MeshPermissions
import com.sudhakar.meshlink.permissions.PermissionItemStatus
import com.sudhakar.meshlink.routing.MeshRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Coordinates permissions, radio monitoring, [NearbyConnectionsManager], [MeshRouter],
 * and Room-backed [MeshRepository] across configuration changes.
 */
class MeshViewModel(application: Application) : AndroidViewModel(application) {

    private val nearbyManager = NearbyConnectionsManager(application)
    private val radioMonitor = RadioStateMonitor(application)
    private val repository = MeshRepository(
        MeshDatabase.getInstance(application).chatMessageDao()
    )

    private val meshRouter = MeshRouter(
        localAliasProvider = nearbyManager::getLocalAlias,
        connectedPeerIdsProvider = { nearbyManager.connectedPeers.value.keys },
        sendBytes = nearbyManager::sendBytes,
        onMessageDelivered = { packet ->
            viewModelScope.launch(Dispatchers.IO) {
                repository.savePacket(packet, isMine = false)
            }
        },
        onRoutingLog = nearbyManager::logExternalEvent
    )

    val connectedPeers: StateFlow<Map<String, String>> = nearbyManager.connectedPeers
    val discoveryStatus: StateFlow<DiscoveryStatus> = nearbyManager.discoveryStatus
    val routingEvents: StateFlow<List<RoutingEvent>> = nearbyManager.routingEvents
    val radioStatus: StateFlow<RadioStatus> = radioMonitor.radioStatus

    val messages: StateFlow<List<ChatMessageEntity>> = repository.observeAllMessages()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val initialAlias: String = resolveInitialAlias()

    private val _aliasInput = MutableStateFlow(initialAlias)
    val aliasInput: StateFlow<String> = _aliasInput.asStateFlow()

    private val _savedAlias = MutableStateFlow(initialAlias)
    val savedAlias: StateFlow<String> = _savedAlias.asStateFlow()

    private val _messageInput = MutableStateFlow("")
    val messageInput: StateFlow<String> = _messageInput.asStateFlow()

    private val _permissionStatuses = MutableStateFlow(
        MeshPermissions.getPermissionStatuses(application)
    )
    val permissionStatuses: StateFlow<List<PermissionItemStatus>> =
        _permissionStatuses.asStateFlow()

    private val _hasRequestedPermissionsOnce = MutableStateFlow(false)
    val hasRequestedPermissionsOnce: StateFlow<Boolean> =
        _hasRequestedPermissionsOnce.asStateFlow()

    private val preloadSeenIdsJob: Job

    init {
        nearbyManager.setLocalAlias(initialAlias)
        nearbyManager.attachMeshRouter(meshRouter)
        radioMonitor.start()
        preloadSeenIdsJob = viewModelScope.launch(Dispatchers.IO) {
            val storedIds = repository.getAllMessageIds()
            meshRouter.preloadSeenIds(storedIds)
            if (storedIds.isNotEmpty()) {
                nearbyManager.logExternalEvent(
                    "DB",
                    "Preloaded ${storedIds.size} seen message IDs from Room"
                )
            }
        }
    }

    fun onAliasChanged(value: String) {
        val bounded = value.take(MAX_ALIAS_LENGTH)
        _aliasInput.value = bounded
        val trimmed = bounded.trim()
        if (trimmed.isNotEmpty()) {
            prefs.edit { putString(KEY_LOCAL_ALIAS, trimmed) }
            _savedAlias.value = trimmed
            nearbyManager.setLocalAlias(trimmed)
        }
    }

    fun saveAlias() {
        if (discoveryStatus.value == DiscoveryStatus.ACTIVE) {
            return
        }
        val cleaned = persistAlias(_aliasInput.value)
        _aliasInput.value = cleaned
        nearbyManager.logExternalEvent("ALIAS", "Saved local alias as \"$cleaned\"")
    }

    private fun resolveInitialAlias(): String {
        val stored = prefs.getString(KEY_LOCAL_ALIAS, null)
            ?.trim()
            ?.take(MAX_ALIAS_LENGTH)
        return if (!stored.isNullOrEmpty()) stored else NearbyConnectionsManager.defaultAlias()
    }

    private fun persistAlias(raw: String): String {
        val cleaned = raw.trim().ifEmpty { NearbyConnectionsManager.defaultAlias() }
            .take(MAX_ALIAS_LENGTH)
        prefs.edit { putString(KEY_LOCAL_ALIAS, cleaned) }
        _savedAlias.value = cleaned
        nearbyManager.setLocalAlias(cleaned)
        return cleaned
    }

    fun onMessageInputChanged(value: String) {
        _messageInput.value = value
    }

    fun sendMessage() {
        val draft = _messageInput.value
        val packet = meshRouter.createAndSendMessage(draft) ?: return
        _messageInput.value = ""
        viewModelScope.launch(Dispatchers.IO) {
            repository.savePacket(packet, isMine = true)
        }
    }

    fun clearMessages() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearAll()
            nearbyManager.logExternalEvent("DB", "Cleared saved messages from Room")
        }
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

        if (preloadSeenIdsJob.isCompleted) {
            _aliasInput.value = persistAlias(_aliasInput.value)
            nearbyManager.startMesh()
        } else {
            viewModelScope.launch {
                preloadSeenIdsJob.join()
                if (discoveryStatus.value == DiscoveryStatus.IDLE) {
                    _aliasInput.value = persistAlias(_aliasInput.value)
                    nearbyManager.startMesh()
                }
            }
        }
    }

    fun clearEventLog() {
        nearbyManager.clearEvents()
    }

    override fun onCleared() {
        radioMonitor.stop()
        nearbyManager.release()
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "meshlink_prefs"
        private const val KEY_LOCAL_ALIAS = "local_alias"
        private const val MAX_ALIAS_LENGTH = 24
    }
}
