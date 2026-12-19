package com.ehan.brainplace.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BrainPlaceDao {
    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    fun sessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    fun messages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    suspend fun messagesOnce(sessionId: String): List<ChatMessageEntity>

    @Insert
    suspend fun insertSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameSession(id: String, title: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touchSession(id: String, updatedAt: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessages(sessionId: String)

    @Insert
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET content = :content WHERE id = :id")
    suspend fun updateMessage(id: Long, content: String)

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId AND id > :afterId")
    suspend fun deleteMessagesAfter(sessionId: String, afterId: Long)

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    @Query("DELETE FROM chat_sessions")
    suspend fun clearSessions()

    @Query("SELECT * FROM models ORDER BY addedAt DESC")
    fun models(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models")
    suspend fun modelsOnce(): List<ModelEntity>

    @Query("SELECT * FROM models WHERE id = :id")
    suspend fun model(id: String): ModelEntity?

    @Upsert
    suspend fun upsertModel(model: ModelEntity)

    @Query("UPDATE models SET downloadId = :downloadId WHERE id = :id")
    suspend fun setDownloadId(id: String, downloadId: Long?)

    @Query("UPDATE models SET sizeBytes = :sizeBytes WHERE id = :id")
    suspend fun updateModelSize(id: String, sizeBytes: Long)

    @Query("DELETE FROM models WHERE id = :id")
    suspend fun deleteModel(id: String)
}
