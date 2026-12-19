package com.ehan.brainplace.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "chat_messages",
    indices = [Index("sessionId")],
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    /** "user" or "assistant". */
    val role: String,
    val content: String,
    val createdAt: Long,
    val isError: Boolean = false,
)

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val fileName: String,
    val sizeBytes: Long,
    val sourceUrl: String?,
    val isCustom: Boolean,
    /** Name of [com.ehan.brainplace.data.model.ModelFormat], e.g. GGUF or LITERTLM. */
    @ColumnInfo(defaultValue = "GGUF")
    val format: String = "GGUF",
    val architecture: String?,
    /** Name of [com.ehan.brainplace.data.model.GgufChatFormat]. */
    val chatFormat: String?,
    val disableThinking: Boolean,
    val minRamGb: Int,
    val descriptionEn: String?,
    val descriptionId: String?,
    val license: String?,
    val addedAt: Long,
    val downloadId: Long? = null,
)
