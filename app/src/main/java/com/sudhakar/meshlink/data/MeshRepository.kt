package com.sudhakar.meshlink.data

import com.sudhakar.meshlink.routing.MeshPacket
import kotlinx.coroutines.flow.Flow

/**
 * Mediates offline persistence of mesh chat packets and seen message IDs in Room.
 */
class MeshRepository(private val chatMessageDao: ChatMessageDao) {

    fun observeAllMessages(): Flow<List<ChatMessageEntity>> =
        chatMessageDao.observeAllMessages()

    suspend fun savePacket(packet: MeshPacket, isMine: Boolean) {
        chatMessageDao.insertMessage(packet.toEntity(isMine = isMine))
    }

    suspend fun getAllMessageIds(): List<String> =
        chatMessageDao.getAllMessageIds()

    suspend fun clearAll() {
        chatMessageDao.clearAll()
    }
}
