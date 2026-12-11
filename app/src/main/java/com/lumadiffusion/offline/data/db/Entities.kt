package com.lumadiffusion.offline.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "chat_threads")
data class ChatThreadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatThreadEntity::class,
            parentColumns = ["id"],
            childColumns = ["threadId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["threadId"])]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val threadId: Long,
    val role: String, // "USER" or "ASSISTANT"
    val prompt: String,
    val negativePrompt: String = "",
    val resolution: Int = 512,
    val steps: Int = 1,
    val seed: Long = 42L,
    val status: String = "COMPLETED", // QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED
    val imagePath: String? = null,
    val errorText: String? = null,
    val durationMs: Long = 0L,
    val peakRssMb: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
