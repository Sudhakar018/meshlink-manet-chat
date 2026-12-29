package com.sudhakar.meshlink.routing

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.nio.charset.CharacterCodingException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Kotlin multi-hop flooding router with TTL limiting and seen-ID deduplication.
 *
 * Intentionally free of Android Context, `org.json`, and Play Services imports so routing
 * behavior can be unit-tested directly on the JVM.
 */
class MeshRouter(
    private val localAliasProvider: () -> String,
    private val connectedPeerIdsProvider: () -> Set<String>,
    private val sendBytes: (endpointId: String, bytes: ByteArray) -> Unit,
    private val onMessageDelivered: (MeshPacket) -> Unit,
    private val onRoutingLog: (tag: String, message: String) -> Unit,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    // Atomic set so concurrent Nearby callbacks and startup preloading never double-deliver.
    private val seenMessageIds: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap())

    /**
     * Preloads previously stored message IDs (e.g., from Room) so duplicate suppression
     * survives app restarts.
     */
    fun preloadSeenIds(ids: Collection<String>) {
        ids.forEach { id ->
            if (id.isNotBlank()) {
                seenMessageIds.add(id)
            }
        }
    }

    /**
     * Creates a new local outgoing message, marks it as seen, serializes it to UTF-8 JSON,
     * and broadcasts it to every currently connected peer endpoint.
     *
     * Returns the created [MeshPacket], or `null` if [text] is blank.
     */
    fun createAndSendMessage(text: String): MeshPacket? {
        val cleanedText = text.trim()
        if (cleanedText.isEmpty()) {
            return null
        }

        val alias = resolvedLocalAlias()
        val packet = MeshPacket(
            messageId = idGenerator(),
            senderName = alias,
            text = cleanedText,
            timestamp = clock(),
            ttl = MeshPacket.DEFAULT_TTL,
            hopPath = listOf(alias)
        )
        seenMessageIds.add(packet.messageId)

        val bytes = encodePacket(packet)
        val targets = connectedPeerIdsProvider()
        targets.forEach { endpointId ->
            sendBytes(endpointId, bytes)
        }
        onRoutingLog(
            TAG_SENT,
            "SENT id=${packet.messageId} ttl=${packet.ttl} to ${targets.size} peers"
        )
        return packet
    }

    /**
     * Handles an incoming raw UTF-8 JSON payload received from [sourceEndpointId].
     */
    fun onReceiveBytes(sourceEndpointId: String, bytes: ByteArray) {
        val packet = decodePacketOrNull(sourceEndpointId, bytes) ?: return

        if (packet.messageId.isBlank()) {
            onRoutingLog(
                TAG_ERROR,
                "Ignored packet with blank messageId from $sourceEndpointId"
            )
            return
        }

        if (!seenMessageIds.add(packet.messageId)) {
            onRoutingLog(
                TAG_DROPPED,
                "DROPPED (Duplicate) id=${packet.messageId}"
            )
            return
        }

        onMessageDelivered(packet)

        if (packet.ttl <= 1) {
            onRoutingLog(
                TAG_STOPPED,
                "STOPPED (TTL Expired) id=${packet.messageId}"
            )
            return
        }

        val alias = resolvedLocalAlias()
        val forwardedPacket = packet.copy(
            ttl = packet.ttl - 1,
            hopPath = packet.hopPath + alias
        )
        val forwardedBytes = encodePacket(forwardedPacket)
        val targets = connectedPeerIdsProvider().filter { it != sourceEndpointId }
        targets.forEach { endpointId ->
            sendBytes(endpointId, forwardedBytes)
        }
        onRoutingLog(
            TAG_FORWARDED,
            "FORWARDED id=${forwardedPacket.messageId} ttl=${forwardedPacket.ttl} to ${targets.size} peers"
        )
    }

    private fun encodePacket(packet: MeshPacket): ByteArray =
        json.encodeToString(MeshPacket.serializer(), packet).encodeToByteArray()

    private fun decodePacketOrNull(sourceEndpointId: String, bytes: ByteArray): MeshPacket? {
        return try {
            val rawJson = bytes.decodeToString(throwOnInvalidSequence = true)
            json.decodeFromString(MeshPacket.serializer(), rawJson)
        } catch (e: CharacterCodingException) {
            onRoutingLog(
                TAG_ERROR,
                "Malformed UTF-8 payload from $sourceEndpointId: ${e.message ?: "invalid encoding"}"
            )
            null
        } catch (e: SerializationException) {
            onRoutingLog(
                TAG_ERROR,
                "Malformed JSON packet from $sourceEndpointId: ${e.message ?: "decode error"}"
            )
            null
        } catch (e: IllegalArgumentException) {
            onRoutingLog(
                TAG_ERROR,
                "Invalid packet payload from $sourceEndpointId: ${e.message ?: "invalid input"}"
            )
            null
        }
    }

    private fun resolvedLocalAlias(): String =
        localAliasProvider().trim().ifEmpty { DEFAULT_FALLBACK_ALIAS }

    companion object {
        const val TAG_SENT = "SENT"
        const val TAG_FORWARDED = "FORWARDED"
        const val TAG_DROPPED = "DROPPED"
        const val TAG_STOPPED = "STOPPED"
        const val TAG_ERROR = "ERROR"

        private const val DEFAULT_FALLBACK_ALIAS = "MeshNode"
    }
}
