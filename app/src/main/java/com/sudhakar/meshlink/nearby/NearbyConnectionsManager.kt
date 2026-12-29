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
import com.sudhakar.meshlink.routing.MeshRouter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/**
 * Manages offline peer-to-peer mesh discovery, advertising, auto-connections, and byte payload
 * transport using Google Play Services Nearby Connections with [Strategy.P2P_CLUSTER].
 */
class NearbyConnectionsManager(context: Context) {

    private val connectionsClient: ConnectionsClient =
        Nearby.getConnectionsClient(context.applicationContext)

    private val eventIdCounter = AtomicLong(1L)
    private val retryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Unique per-session ID used to break tie-breaker conflicts when two nodes share an alias.
    private val localNodeId: String =
        UUID.randomUUID().toString().replace("-", "").take(NODE_ID_LENGTH)

    // In-memory local node alias and the active advertised endpoint identity for this session.
    private var localAlias: String = defaultAlias()
    private var activeAlias: String = localAlias
    private var activeEndpointName: String = formatEndpointName(activeAlias, localNodeId)

    // Tracks discovered endpoints, display names, active handshakes, and single-retry state.
    private val discoveredEndpoints = mutableMapOf<String, String>()
    private val knownPeerNames = mutableMapOf<String, String>()
    private val pendingConnectionEndpoints = mutableSetOf<String>()
    private val initiatedEndpoints = mutableSetOf<String>()
    private val retriedEndpoints = mutableSetOf<String>()
    private val retryJobs = mutableMapOf<String, Job>()
    private var isAdvertising = false
    private var isDiscovering = false

    @Volatile
    private var meshRouter: MeshRouter? = null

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

        val cleanedAlias = localAlias.trim().ifEmpty { defaultAlias() }
        localAlias = cleanedAlias
        activeAlias = cleanedAlias
        activeEndpointName = formatEndpointName(cleanedAlias, localNodeId)

        _discoveryStatus.value = DiscoveryStatus.ACTIVE
        logEvent(TAG_MESH, "Starting mesh as \"$cleanedAlias\" [$localNodeId] ($SERVICE_ID)")

        startAdvertising(activeEndpointName, cleanedAlias)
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

        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
        retriedEndpoints.clear()
        discoveredEndpoints.clear()
        knownPeerNames.clear()
        pendingConnectionEndpoints.clear()
        initiatedEndpoints.clear()

        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()

        isAdvertising = false
        isDiscovering = false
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
     * Attaches the [MeshRouter] that handles incoming [Payload.Type.BYTES] packets.
     */
    fun attachMeshRouter(router: MeshRouter?) {
        meshRouter = router
    }

    /**
     * Sends raw UTF-8 JSON bytes as a Nearby [Payload.Type.BYTES] payload to [endpointId].
     */
    fun sendBytes(endpointId: String, bytes: ByteArray) {
        val peerName = _connectedPeers.value[endpointId] ?: endpointId
        if (bytes.size > ConnectionsClient.MAX_BYTES_DATA_SIZE) {
            logEvent(
                TAG_ERROR,
                "Payload too large (${bytes.size} B) for $peerName ($endpointId)"
            )
            return
        }

        connectionsClient.sendPayload(endpointId, Payload.fromBytes(bytes))
            .addOnFailureListener { error ->
                logEvent(
                    TAG_ERROR,
                    "Send to $peerName ($endpointId) failed: ${describeError(error)}"
                )
            }
    }

    /**
     * Cleans up all Nearby resources when the owning component is destroyed.
     */
    fun release() {
        meshRouter = null
        stopMesh()
        retryScope.cancel()
    }

    private fun startAdvertising(endpointName: String, displayAlias: String) {
        val options = AdvertisingOptions.Builder()
            .setStrategy(STRATEGY)
            .build()

        connectionsClient.startAdvertising(
            endpointName,
            SERVICE_ID,
            connectionLifecycleCallback,
            options
        ).addOnSuccessListener {
            isAdvertising = true
            updateDiscoveryStatus()
            logEvent(TAG_ADVERTISING, "Advertising started as \"$displayAlias\"")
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
            val remote = parseEndpointName(info.endpointName, fallback = endpointId)
            val peerName = remote.alias
            discoveredEndpoints[endpointId] = peerName
            knownPeerNames[endpointId] = peerName
            logEvent(TAG_DISCOVERED, "Found $peerName ($endpointId)")

            if (_connectedPeers.value.containsKey(endpointId) ||
                pendingConnectionEndpoints.contains(endpointId) ||
                retryJobs.containsKey(endpointId)
            ) {
                return
            }

            if (!shouldInitiateConnection(remote)) {
                logEvent(
                    TAG_DISCOVERED,
                    "Waiting for $peerName ($endpointId) to initiate (tie-breaker)"
                )
                return
            }

            requestConnectionToEndpoint(endpointId, peerName, isRetry = false)
        }

        override fun onEndpointLost(endpointId: String) {
            val peerName = discoveredEndpoints.remove(endpointId)
                ?: _connectedPeers.value[endpointId]
                ?: knownPeerNames[endpointId]
                ?: endpointId
            retryJobs.remove(endpointId)?.cancel()
            retriedEndpoints.remove(endpointId)
            if (!_connectedPeers.value.containsKey(endpointId) &&
                !pendingConnectionEndpoints.contains(endpointId)
            ) {
                knownPeerNames.remove(endpointId)
            }
            logEvent(TAG_LOST, "Lost $peerName ($endpointId)")
        }
    }

    private fun requestConnectionToEndpoint(
        endpointId: String,
        peerName: String,
        isRetry: Boolean
    ) {
        if (_discoveryStatus.value != DiscoveryStatus.ACTIVE ||
            _connectedPeers.value.containsKey(endpointId) ||
            pendingConnectionEndpoints.contains(endpointId)
        ) {
            return
        }

        pendingConnectionEndpoints.add(endpointId)
        initiatedEndpoints.add(endpointId)
        connectionsClient.requestConnection(
            activeEndpointName,
            endpointId,
            connectionLifecycleCallback
        ).addOnSuccessListener {
            val suffix = if (isRetry) " (retry)" else ""
            logEvent(TAG_CONNECTING, "Requested link to $peerName ($endpointId)$suffix")
        }.addOnFailureListener { error ->
            pendingConnectionEndpoints.remove(endpointId)
            initiatedEndpoints.remove(endpointId)
            val statusCode = (error as? ApiException)?.statusCode
            when (statusCode) {
                ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT -> {
                    retryJobs.remove(endpointId)?.cancel()
                    logEvent(TAG_CONNECTING, "Already connected to $peerName ($endpointId)")
                }

                ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR -> {
                    logEvent(
                        TAG_ERROR,
                        "Request to $peerName ($endpointId) failed: ${describeError(error)}"
                    )
                    scheduleIoErrorRetry(endpointId, peerName, isRetry)
                }

                else -> {
                    logEvent(
                        TAG_ERROR,
                        "Request to $peerName ($endpointId) failed: ${describeError(error)}"
                    )
                }
            }
        }
    }

    private fun scheduleIoErrorRetry(
        endpointId: String,
        peerName: String,
        wasRetry: Boolean
    ) {
        if (wasRetry || retriedEndpoints.contains(endpointId)) {
            return
        }
        if (_discoveryStatus.value != DiscoveryStatus.ACTIVE ||
            !discoveredEndpoints.containsKey(endpointId) ||
            _connectedPeers.value.containsKey(endpointId) ||
            pendingConnectionEndpoints.contains(endpointId)
        ) {
            return
        }

        retriedEndpoints.add(endpointId)
        val delayMs = Random.nextLong(RETRY_MIN_DELAY_MS, RETRY_MAX_DELAY_MS + 1L)
        logEvent(
            TAG_CONNECTING,
            "Retrying $peerName ($endpointId) in ${delayMs}ms after error 8012"
        )

        retryJobs.remove(endpointId)?.cancel()
        retryJobs[endpointId] = retryScope.launch {
            delay(delayMs.milliseconds)
            retryJobs.remove(endpointId)
            if (_discoveryStatus.value != DiscoveryStatus.ACTIVE ||
                !discoveredEndpoints.containsKey(endpointId) ||
                _connectedPeers.value.containsKey(endpointId) ||
                pendingConnectionEndpoints.contains(endpointId)
            ) {
                return@launch
            }
            val currentPeerName = discoveredEndpoints[endpointId] ?: peerName
            requestConnectionToEndpoint(endpointId, currentPeerName, isRetry = true)
        }
    }

    private fun formatEndpointName(alias: String, nodeId: String): String =
        "$alias$ENDPOINT_NAME_DELIMITER$nodeId"

    private fun parseEndpointName(rawName: String, fallback: String): ParsedEndpointName {
        if (rawName.isBlank()) {
            return ParsedEndpointName(alias = fallback, nodeId = "")
        }
        val delimiterIndex = rawName.lastIndexOf(ENDPOINT_NAME_DELIMITER)
        if (delimiterIndex > 0 && delimiterIndex < rawName.lastIndex) {
            val candidateId = rawName.substring(delimiterIndex + 1)
            val candidateAlias = rawName.substring(0, delimiterIndex)
            if (candidateAlias.isNotBlank() && NODE_ID_REGEX.matches(candidateId)) {
                return ParsedEndpointName(alias = candidateAlias, nodeId = candidateId)
            }
        }
        return ParsedEndpointName(alias = rawName, nodeId = "")
    }

    private fun shouldInitiateConnection(remote: ParsedEndpointName): Boolean {
        val aliasComparison = activeAlias.compareTo(remote.alias)
        if (aliasComparison != 0) {
            return aliasComparison < 0
        }
        return localNodeId.compareTo(remote.nodeId) < 0
    }

    private data class ParsedEndpointName(
        val alias: String,
        val nodeId: String
    )

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val peerName = parseEndpointName(info.endpointName, fallback = endpointId).alias
            knownPeerNames[endpointId] = peerName
            retryJobs.remove(endpointId)?.cancel()
            pendingConnectionEndpoints.add(endpointId)
            logEvent(TAG_CONNECTING, "Auto-accepting link from $peerName ($endpointId)")

            connectionsClient.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener { error ->
                    pendingConnectionEndpoints.remove(endpointId)
                    initiatedEndpoints.remove(endpointId)
                    logEvent(
                        TAG_ERROR,
                        "Failed to accept $peerName ($endpointId): ${describeError(error)}"
                    )
                }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pendingConnectionEndpoints.remove(endpointId)
            val wasInitiator = initiatedEndpoints.remove(endpointId)
            val peerName = knownPeerNames[endpointId]
                ?: discoveredEndpoints[endpointId]
                ?: endpointId

            when (result.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    retryJobs.remove(endpointId)?.cancel()
                    retriedEndpoints.remove(endpointId)
                    _connectedPeers.update { current ->
                        current + (endpointId to peerName)
                    }
                    logEvent(TAG_CONNECTED, "$peerName ($endpointId)")
                }

                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> {
                    if (!discoveredEndpoints.containsKey(endpointId)) {
                        knownPeerNames.remove(endpointId)
                    }
                    logEvent(TAG_REJECTED, "Rejected by $peerName ($endpointId)")
                }

                ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR -> {
                    if (!discoveredEndpoints.containsKey(endpointId)) {
                        knownPeerNames.remove(endpointId)
                    }
                    logEvent(
                        TAG_ERROR,
                        "Connection to $peerName ($endpointId) failed: " +
                            statusCodeLabel(result.status.statusCode)
                    )
                    if (wasInitiator) {
                        scheduleIoErrorRetry(
                            endpointId = endpointId,
                            peerName = peerName,
                            wasRetry = retriedEndpoints.contains(endpointId)
                        )
                    }
                }

                ConnectionsStatusCodes.STATUS_ERROR -> {
                    if (!discoveredEndpoints.containsKey(endpointId)) {
                        knownPeerNames.remove(endpointId)
                    }
                    logEvent(TAG_ERROR, "Connection error with $peerName ($endpointId)")
                }

                else -> {
                    if (!discoveredEndpoints.containsKey(endpointId)) {
                        knownPeerNames.remove(endpointId)
                    }
                    logEvent(
                        TAG_ERROR,
                        "Connection to $peerName ($endpointId) failed: " +
                            statusCodeLabel(result.status.statusCode)
                    )
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            pendingConnectionEndpoints.remove(endpointId)
            initiatedEndpoints.remove(endpointId)
            retryJobs.remove(endpointId)?.cancel()
            retriedEndpoints.remove(endpointId)
            val peerName = _connectedPeers.value[endpointId]
                ?: knownPeerNames.remove(endpointId)
                ?: discoveredEndpoints[endpointId]
                ?: endpointId
            knownPeerNames.remove(endpointId)
            _connectedPeers.update { current -> current - endpointId }
            logEvent(TAG_DISCONNECTED, "$peerName ($endpointId)")
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) {
                return
            }
            val bytes = payload.asBytes() ?: return
            meshRouter?.onReceiveBytes(endpointId, bytes)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            // BYTES payloads are delivered completely in onPayloadReceived.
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
        private const val NODE_ID_LENGTH = 8
        private const val ENDPOINT_NAME_DELIMITER = "|"
        private val NODE_ID_REGEX = Regex("^[0-9a-f]{$NODE_ID_LENGTH}$")
        private const val RETRY_MIN_DELAY_MS = 1_500L
        private const val RETRY_MAX_DELAY_MS = 2_500L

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
