package com.example.domain.engine

import com.example.domain.model.ChatMessage
import com.example.domain.model.Citation
import com.example.domain.model.LocalModelStatus
import com.example.domain.model.SourceDocument
import com.example.domain.model.SourcePage
import com.example.domain.model.SummaryResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface StreamEvent {
    data class Token(val delta: String) : StreamEvent
    data class CitationsReady(val citations: List<Citation>) : StreamEvent
    data class Completed(
        val fullText: String,
        val citations: List<Citation>,
        val isPreview: Boolean,
        val engineLabel: String
    ) : StreamEvent
    data class Failed(val message: String) : StreamEvent
}

data class ChatContext(
    val notebookId: String,
    val notebookTitle: String,
    val question: String,
    val history: List<ChatMessage>,
    val selectedSources: List<SourceDocument>,
    val sourcePages: Map<String, List<SourcePage>>
)

/**
 * Unified contract implemented by:
 * 1) OdysseusRemoteAiEngine (self-hosted REST + SSE streaming)
 * 2) LocalPreviewAiEngine (clearly labeled placeholder engine when no server or Firebase AI is active)
 * 3) OnDeviceModelEngineAdapter (future offline on-device runtime)
 */
interface ResearchAiEngine {
    val label: String
    val isPreviewEngine: Boolean

    fun streamAnswer(context: ChatContext): Flow<StreamEvent>

    suspend fun generateSummary(
        notebookId: String,
        notebookTitle: String,
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>
    ): Result<SummaryResult>
}

/**
 * Clean abstraction for plugging in an offline on-device LLM runtime later
 * (e.g., LiteRT-LM, MediaPipe LLM Inference API, or llama.cpp via JNI)
 * without changing any ViewModel or Compose screen.
 */
interface OnDeviceModelRuntime {
    val status: StateFlow<LocalModelStatus>
    val supportedFormats: List<String>

    suspend fun loadModel(modelPath: String): Result<Unit>
    suspend fun unloadModel()
    fun generateStream(systemPrompt: String, userPrompt: String): Flow<String>
}

/**
 * Clean abstraction for future local vector embeddings / semantic chunk retrieval.
 */
interface LocalEmbeddingEngine {
    val isReady: Boolean
    suspend fun embed(texts: List<String>): Result<List<FloatArray>>
}
