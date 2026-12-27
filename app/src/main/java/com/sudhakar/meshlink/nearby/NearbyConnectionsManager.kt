package com.sudhakar.meshlink.nearby

import android.content.Context
import android.os.Build
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Manages offline peer-to-peer mesh discovery, advertising, and auto-connections
 * using Google Play Services Nearby Connections with [Strategy.P2P_CLUSTER].
 *
 * Scoped to Issue #2: neighbor discovery, connection lifecycle, and event logging.
 * Payload storage (Room DB) and multi-hop forwarding are deferred to later issues.
 */
class NearbyConnectionsManager(context: Context) {

    private val connectionsClient: ConnectionsClient =
        Nearby.getConnectionsClient(context.applicationContext)

    private val eventIdCounter = AtomicLong(1L)

    // In-memory local node alias advertised to nearby peers.
    private var localAlias: String = defaultAlias()

    // Tracks pending endpoint names and active connection requests to avoid duplicate calls.
    private val pendingEndpointNames = mutableMapOf<String, String>()
    private val inFlightConnections = mutableSetOf<String>()
    private var isAdvertising = false
    private var isDiscovering = false

    private val _connectedPeers = MutableStateFlow<Map<String, String>>(emptyMap())
    val connectedPeers: StateFlow<Map<String, String>> = _connectedPeers.asStateFlow()

    private val _discoveryStatus = MutableStateFlow(DiscoveryStatus.IDLE)
    val discoveryStatus: StateFlow<DiscoveryStatus> = _discoveryStatus.asStateFlow()

    private val _routingEvents = MutableStateFlow<List<RoutingEvent>>(emptyList())
    val routingEvents: StateFlow<List<RoutingEvent>> = _routingEvents.asStateFlow()

    /**
     * Updates the in-memory local user alias used when advertising.
     * Blank input falls back to the default device-derived alias.
     */
    fun setLocalAlias(alias: String) {
        val cleaned = alias.trim().ifEmpty { defaultAlias() }.take(MAX_ALIAS_LENGTH)
        localAlias = cleaned
    }

    fun getLocalAlias(): String = localAlias

    /**
     * Starts both advertising and discovery simultaneously under [SERVICE_ID].
     */
    fun startMesh() {
        if (_discoveryStatus.value == DiscoveryStatus.ACTIVE) {
            return
        }

        val activeAlias = localAlias.trim().ifEmpty { defaultAlias() }
        localAlias = activeAlias

        _discoveryStatus.value = DiscoveryStatus.ACTIVE
        logEvent(TAG_MESH, "Starting mesh as \"$activeAlias\" ($SERVICE_ID)")

        startAdvertising(activeAlias)
        startDiscovery()
    }

    /**
     * Stops advertising, stops discovery, and disconnects all active mesh peers.
     */
    fun stopMesh() {
        val wasActive = _discoveryStatus.value == DiscoveryStatus.ACTIVE ||
            isAdvertising ||
            isDiscovering ||
            _connectedPeers.value.isNotEmpty()

        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()

        isAdvertising = false
        isDiscovering = false
        pendingEndpointNames.clear()
        inFlightConnections.clear()
        _connectedPeers.value = emptyMap()
        _discoveryStatus.value = DiscoveryStatus.IDLE

        if (wasActive) {
            logEvent(TAG_STOPPED, "Mesh stopped; cleared peers and halted radio discovery")
        }
    }

    /**
     * Clears the visible routing event log without altering mesh state.
     */
    fun clearEvents() {
        _routingEvents.value = emptyList()
    }

    /**
     * Logs a non-Nearby operational event (e.g., radio warning or permission denial).
     */
    fun logExternalEvent(tag: String, message: String) {
        logEvent(tag, message)
    }

    /**
     * Cleans up all Nearby resources when the owning component is destroyed.
     */
    fun release() {
        stopMesh()
    }

    private fun startAdvertising(alias: String) {
        val options = AdvertisingOptions.Builder()
            .setStrategy(STRATEGY)
            .build()

        connectionsClient.startAdvertising(
            alias,
            SERVICE_ID,
            connectionLifecycleCallback,
            options
        ).addOnSuccessListener {
            isAdvertising = true
            updateDiscoveryStatus()
            logEvent(TAG_ADVERTISING, "Advertising started as \"$alias\"")
        }.addOnFailureListener { error ->
            isAdvertising = false
            updateDiscoveryStatus()
            logEvent(TAG_ERROR, "Advertising failed: ${describeError(error)}")
        }
    }

    private fun startDiscovery() {
        val options = DiscoveryOptions.Builder()
            .setStrategy(STRATEGY)
            .build()

        connectionsClient.startDiscovery(
            SERVICE_ID,
            endpointDiscoveryCallback,
            options
        ).addOnSuccessListener {
            isDiscovering = true
            updateDiscoveryStatus()
            logEvent(TAG_DISCOVERY, "Discovery started (P2P_CLUSTER)")
        }.addOnFailureListener { error ->
            isDiscovering = false
            updateDiscoveryStatus()
            logEvent(TAG_ERROR, "Discovery failed: ${describeError(error)}")
        }
    }

    private fun updateDiscoveryStatus() {
        // Keep ACTIVE if at least one of advertising or discovery succeeded.
        _discoveryStatus.value = if (isAdvertising || isDiscovering) {
            DiscoveryStatus.ACTIVE
        } else {
            DiscoveryStatus.IDLE
        }
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val peerName = info.endpointName.ifBlank { endpointId }
            pendingEndpointNames[endpointId] = peerName
            logEvent(TAG_DISCOVERED, "Found $peerName ($endpointId)")

            if (_connectedPeers.value.containsKey(endpointId) ||
                inFlightConnections.contains(endpointId)
            ) {
                return
            }

            inFlightConnections.add(endpointId)
            connectionsClient.requestConnection(
                localAlias,
                endpointId,
                connectionLifecycleCallback
            ).addOnSuccessListener {
                logEvent(TAG_CONNECTING, "Requested link to $peerName ($endpointId)")
            }.addOnFailureListener { error ->
                inFlightConnections.remove(endpointId)
                val statusCode = (error as? ApiException)?.statusCode
                if (statusCode == ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT) {
                    logEvent(TAG_CONNECTING, "Already connected to $peerName ($endpointId)")
                } else {
                    logEvent(
                        TAG_ERROR,
                        "Request to $peerName ($endpointId) failed: ${describeError(error)}"
                    )
                }
            }
        }

        override fun onEndpointLost(endpointId: String) {
            val peerName = pendingEndpointNames.remove(endpointId)
                ?: _connectedPeers.value[endpointId]
                ?: endpointId
            inFlightConnections.remove(endpointId)
            logEvent(TAG_LOST, "Lost $peerName ($endpointId)")
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val peerName = info.endpointName.ifBlank { endpointId }
            pendingEndpointNames[endpointId] = peerName
            inFlightConnections.add(endpointId)
            logEvent(TAG_CONNECTING, "Auto-accepting link from $peerName ($endpointId)")

            connectionsClient.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener { error ->
                    inFlightConnections.remove(endpointId)
                    logEvent(
                        TAG_ERROR,
                        "Failed to accept $peerName ($endpointId): ${describeError(error)}"
                    )
                }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            inFlightConnections.remove(endpointId)
            val peerName = pendingEndpointNames[endpointId] ?: endpointId

            when (result.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    _connectedPeers.update { current ->
                        current + (endpointId to peerName)
                    }
                    logEvent(TAG_CONNECTED, "$peerName ($endpointId)")
                }

                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> {
                    pendingEndpointNames.remove(endpointId)
                    logEvent(TAG_REJECTED, "Rejected by $peerName ($endpointId)")
                }

                ConnectionsStatusCodes.STATUS_ERROR -> {
                    pendingEndpointNames.remove(endpointId)
                    logEvent(TAG_ERROR, "Connection error with $peerName ($endpointId)")
                }

                else -> {
                    pendingEndpointNames.remove(endpointId)
                    logEvent(
                        TAG_ERROR,
                        "Connection to $peerName ($endpointId) failed: " +
                            statusCodeLabel(result.status.statusCode)
                    )
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            inFlightConnections.remove(endpointId)
            val peerName = _connectedPeers.value[endpointId]
                ?: pendingEndpointNames.remove(endpointId)
                ?: endpointId
            pendingEndpointNames.remove(endpointId)
            _connectedPeers.update { current -> current - endpointId }
            logEvent(TAG_DISCONNECTED, "$peerName ($endpointId)")
        }
    }

    // Payload reception is intentionally deferred beyond Issue #2.
    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            // No-op until messaging/routing issues are implemented.
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            // No-op until messaging/routing issues are implemented.
        }
    }

    private fun logEvent(tag: String, message: String) {
        val entry = RoutingEvent(
            id = eventIdCounter.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            tag = tag,
            message = message
        )
        _routingEvents.update { current ->
            (current + entry).takeLast(MAX_LOG_ENTRIES)
        }
    }

    private fun describeError(error: Throwable): String {
        val apiException = error as? ApiException
        return if (apiException != null) {
            statusCodeLabel(apiException.statusCode)
        } else {
            error.message ?: error.javaClass.simpleName
        }
    }

    private fun statusCodeLabel(code: Int): String = when (code) {
        ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING -> "Already advertising ($code)"
        ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING -> "Already discovering ($code)"
        ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT -> "Already connected ($code)"
        ConnectionsStatusCodes.STATUS_OUT_OF_ORDER_API_CALL -> "Out-of-order API call ($code)"
        ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN -> "Endpoint unknown ($code)"
        ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR -> "Endpoint I/O error ($code)"
        ConnectionsStatusCodes.STATUS_RADIO_ERROR ->
            "Radio error — ensure Wi-Fi and Bluetooth are ON ($code)"
        else -> {
            val label = ConnectionsStatusCodes.getStatusCodeString(code)
            if (label.isNotBlank()) "$label ($code)" else CommonStatusCodes.getStatusCodeString(code) + " ($code)"
        }
    }

    companion object {
        const val SERVICE_ID = "com.sudhakar.meshlink.MANET"
        val STRATEGY: Strategy = Strategy.P2P_CLUSTER

        private const val MAX_ALIAS_LENGTH = 24
        private const val MAX_LOG_ENTRIES = 200

        private const val TAG_MESH = "MESH"
        private const val TAG_ADVERTISING = "ADVERTISING"
        private const val TAG_DISCOVERY = "DISCOVERY"
        private const val TAG_DISCOVERED = "DISCOVERED"
        private const val TAG_CONNECTING = "CONNECTING"
        private const val TAG_CONNECTED = "CONNECTED"
        private const val TAG_REJECTED = "REJECTED"
        private const val TAG_DISCONNECTED = "DISCONNECTED"
        private const val TAG_LOST = "LOST"
        private const val TAG_STOPPED = "STOPPED"
        private const val TAG_ERROR = "ERROR"

        fun defaultAlias(): String =
            Build.MODEL?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_ALIAS_LENGTH) ?: "MeshNode"
    }
}
