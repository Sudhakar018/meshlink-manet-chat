package com.sudhakar.meshlink.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, messageId ASC")
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT messageId FROM chat_messages")
    suspend fun getAllMessageIds(): List<String>

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}
