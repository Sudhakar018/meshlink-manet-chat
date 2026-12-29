package com.sudhakar.meshlink.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.sudhakar.meshlink.routing.MeshPacket

/**
 * Room SQLite representation of a sent or received mesh chat message.
 */
@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey
    val messageId: String,
    val senderName: String,
    val text: String,
    val timestamp: Long,
    val hopPathCsv: String,
    val hopCount: Int,
    val isMine: Boolean
) {
    fun hopPathList(): List<String> =
        hopPathCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

fun MeshPacket.toEntity(isMine: Boolean): ChatMessageEntity =
    ChatMessageEntity(
        messageId = messageId,
        senderName = senderName,
        text = text,
        timestamp = timestamp,
        hopPathCsv = hopPath.joinToString(","),
        hopCount = hopPath.size,
        isMine = isMine
    )
