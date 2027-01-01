package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "notebooks")
data class NotebookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val accentIndex: Int,
    val summary: String?,
    val summaryTakeawaysJson: String,
    val suggestedQuestionsJson: String,
    val summaryIsPreview: Boolean,
    val remoteId: String?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "sources",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("notebookId")]
)
data class SourceEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val title: String,
    val type: String,
    val category: String = "DOCUMENT",
    val localPath: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val isSelectedForChat: Boolean,
    val remoteId: String?,
    val syncStatus: String = "LOCAL_ONLY",
    val extractionNote: String?,
    val importedAt: Long
)

@Entity(
    tableName = "source_pages",
    foreignKeys = [
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sourceId"), Index(value = ["sourceId", "pageNumber"], unique = true)]
)
data class SourcePageEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val pageNumber: Int,
    val text: String
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("notebookId")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val role: String,
    val content: String,
    val citationsJson: String,
    val isPreviewResponse: Boolean,
    val engineLabel: String?,
    val createdAt: Long
)
