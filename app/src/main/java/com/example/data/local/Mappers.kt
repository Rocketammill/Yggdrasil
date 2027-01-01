package com.example.data.local

import com.example.domain.model.ChatMessage
import com.example.domain.model.Citation
import com.example.domain.model.DocumentType
import com.example.domain.model.MessageRole
import com.example.domain.model.Notebook
import com.example.domain.model.SourceDocument
import com.example.domain.model.SourcePage
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object EntityMappers {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )

    private val citationListAdapter = moshi.adapter<List<Citation>>(
        Types.newParameterizedType(List::class.java, Citation::class.java)
    )

    fun encodeStrings(items: List<String>): String = stringListAdapter.toJson(items)

    fun decodeStrings(json: String): List<String> =
        if (json.isBlank()) emptyList()
        else runCatching { stringListAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())

    fun encodeCitations(items: List<Citation>): String = citationListAdapter.toJson(items)

    fun decodeCitations(json: String): List<Citation> =
        if (json.isBlank()) emptyList()
        else runCatching { citationListAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())

    fun NotebookWithCounts.toDomain(): Notebook = Notebook(
        id = id,
        title = title,
        description = description,
        accentIndex = accentIndex,
        summary = summary,
        summaryTakeaways = decodeStrings(summaryTakeawaysJson),
        suggestedQuestions = decodeStrings(suggestedQuestionsJson),
        summaryIsPreview = summaryIsPreview,
        remoteId = remoteId,
        sourceCount = sourceCount,
        messageCount = messageCount,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun SourceEntity.toDomain(): SourceDocument = SourceDocument(
        id = id,
        notebookId = notebookId,
        title = title,
        type = runCatching { DocumentType.valueOf(type) }.getOrDefault(DocumentType.TXT),
        category = runCatching { com.example.domain.model.SourceCategory.valueOf(category) }
            .getOrDefault(com.example.domain.model.SourceCategory.DOCUMENT),
        localPath = localPath,
        pageCount = pageCount,
        sizeBytes = sizeBytes,
        isSelectedForChat = isSelectedForChat,
        remoteId = remoteId,
        syncStatus = runCatching { com.example.domain.model.RemoteSyncStatus.valueOf(syncStatus) }
            .getOrDefault(com.example.domain.model.RemoteSyncStatus.LOCAL_ONLY),
        extractionNote = extractionNote,
        importedAt = importedAt
    )

    fun SourcePageEntity.toDomain(): SourcePage = SourcePage(
        id = id,
        sourceId = sourceId,
        pageNumber = pageNumber,
        text = text
    )

    fun ChatMessageEntity.toDomain(): ChatMessage = ChatMessage(
        id = id,
        notebookId = notebookId,
        role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.ASSISTANT),
        content = content,
        citations = decodeCitations(citationsJson),
        isStreaming = false,
        isPreviewResponse = isPreviewResponse,
        engineLabel = engineLabel,
        createdAt = createdAt
    )
}
