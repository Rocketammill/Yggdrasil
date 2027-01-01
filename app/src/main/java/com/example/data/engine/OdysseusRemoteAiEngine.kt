package com.example.data.engine

import com.example.data.remote.ChatHistoryItemDto
import com.example.data.remote.ChatStreamRequestDto
import com.example.data.remote.OdysseusRemoteClient
import com.example.data.remote.SourceChunkDto
import com.example.data.remote.SummaryRequestDto
import com.example.domain.engine.ChatContext
import com.example.domain.engine.ResearchAiEngine
import com.example.domain.engine.StreamEvent
import com.example.domain.model.EngineSettings
import com.example.domain.model.MessageRole
import com.example.domain.model.SourceDocument
import com.example.domain.model.SourcePage
import com.example.domain.model.SummaryResult
import kotlinx.coroutines.flow.Flow

class OdysseusRemoteAiEngine(
    private val client: OdysseusRemoteClient,
    private val settingsProvider: () -> EngineSettings
) : ResearchAiEngine {

    override val label: String
        get() = settingsProvider().selectedModelId.ifBlank { "Odysseus Server" }

    override val isPreviewEngine: Boolean = false

    override fun streamAnswer(context: ChatContext): Flow<StreamEvent> {
        val settings = settingsProvider()
        val request = ChatStreamRequestDto(
            question = context.question,
            model = settings.selectedModelId.ifBlank { null },
            sourceIds = context.selectedSources.map { it.remoteId ?: it.id },
            history = context.history
                .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
                .takeLast(12)
                .map {
                    ChatHistoryItemDto(
                        role = if (it.role == MessageRole.USER) "user" else "assistant",
                        content = it.content
                    )
                },
            contextChunks = buildContextChunks(context.selectedSources, context.sourcePages, maxChunks = 24)
        )
        return client.streamChat(
            settings = settings,
            notebookId = context.notebookId,
            request = request
        )
    }

    override suspend fun generateSummary(
        notebookId: String,
        notebookTitle: String,
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>
    ): Result<SummaryResult> {
        val settings = settingsProvider()
        val request = SummaryRequestDto(
            sourceIds = sources.map { it.remoteId ?: it.id },
            model = settings.selectedModelId.ifBlank { null },
            contextChunks = buildContextChunks(sources, sourcePages, maxChunks = 32)
        )
        return client.generateSummary(settings, notebookId, request).map { dto ->
            SummaryResult(
                overview = dto.overview,
                takeaways = dto.takeaways,
                suggestedQuestions = dto.suggestedQuestions,
                isPreview = false,
                engineLabel = dto.model?.ifBlank { null } ?: label
            )
        }
    }

    private fun buildContextChunks(
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>,
        maxChunks: Int
    ): List<SourceChunkDto> {
        val chunks = mutableListOf<SourceChunkDto>()
        for (source in sources) {
            val pages = sourcePages[source.id].orEmpty()
            for (page in pages) {
                chunks.add(
                    SourceChunkDto(
                        sourceId = source.id,
                        title = source.title,
                        pageNumber = page.pageNumber,
                        text = page.text.take(2000)
                    )
                )
                if (chunks.size >= maxChunks) return chunks
            }
        }
        return chunks
    }
}
