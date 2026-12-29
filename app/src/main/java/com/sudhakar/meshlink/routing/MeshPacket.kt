package com.sudhakar.meshlink.routing

import kotlinx.serialization.Serializable

/**
 * Wire-format JSON packet relayed across MeshLink nodes.
 * Pure Kotlin model with no Android or Play Services dependencies.
 */
@Serializable
data class MeshPacket(
    val messageId: String,
    val senderName: String,
    val text: String,
    val timestamp: Long,
    val ttl: Int = DEFAULT_TTL,
    val hopPath: List<String>
) {
    companion object {
        const val DEFAULT_TTL = 3
    }
}
