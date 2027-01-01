package com.example.data.engine

import com.example.domain.engine.ChatContext
import com.example.domain.engine.LocalEmbeddingEngine
import com.example.domain.engine.OnDeviceModelRuntime
import com.example.domain.engine.ResearchAiEngine
import com.example.domain.engine.StreamEvent
import com.example.domain.model.Citation
import com.example.domain.model.LocalModelStatus
import com.example.domain.model.MessageRole
import com.example.domain.model.SourceDocument
import com.example.domain.model.SourcePage
import com.example.domain.model.SummaryResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import java.io.File

/**
 * Single conversation message passed to the on-device chat template.
 * `role` is one of "system", "user", or "assistant".
 */
data class ChatTurn(
    val role: String,
    val content: String
)

/**
 * Native inference bridge for running downloaded models (GGUF via llama.cpp)
 * completely offline on device.
 */
interface NativeInferenceBridge {
    suspend fun load(modelFile: File): Result<Unit>
    suspend fun unload()
    fun generateStream(systemPrompt: String, userPrompt: String): Flow<String>
    fun generateStream(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Double
    ): Flow<String> = generateStream(systemPrompt, userPrompt)

    fun generateChatStream(
        messages: List<ChatTurn>,
        maxTokens: Int,
        temperature: Double
    ): Flow<String> {
        val system = messages.firstOrNull { it.role == "system" }?.content.orEmpty()
        val user = messages.lastOrNull { it.role == "user" }?.content.orEmpty()
        return generateStream(system, user, maxTokens, temperature)
    }
}

class LocalFileOnDeviceRuntime(
    private val nativeBridge: NativeInferenceBridge? = null
) : OnDeviceModelRuntime {

    private val _status = MutableStateFlow<LocalModelStatus>(LocalModelStatus.NotInstalled)
    override val status: StateFlow<LocalModelStatus> = _status.asStateFlow()

    override val supportedFormats: List<String> = listOf(".gguf", ".litertlm", ".task")

    private var loadedModelName: String? = null
    private var loadedModelPath: String? = null

    override suspend fun loadModel(modelPath: String): Result<Unit> = runCatching {
        val file = File(modelPath)
        require(file.exists() && file.length() > 0L) {
            "Downloaded model file is missing or empty."
        }
        val modelName = file.nameWithoutExtension
        val format = file.extension.uppercase().ifBlank { "MODEL" }
        _status.value = LocalModelStatus.Loading(modelName, 0.35f)

        if (nativeBridge != null) {
            nativeBridge.load(file).getOrThrow()
        }

        loadedModelName = modelName
        loadedModelPath = file.absolutePath
        _status.value = LocalModelStatus.Ready(modelName = modelName, format = format)
    }.onFailure { err ->
        _status.value = LocalModelStatus.Error(err.localizedMessage ?: "Failed to connect model.")
    }

    override suspend fun unloadModel() {
        nativeBridge?.unload()
        loadedModelName = null
        loadedModelPath = null
        _status.value = LocalModelStatus.NotInstalled
    }

    fun hasNativeBridge(): Boolean = nativeBridge != null

    fun currentModelPath(): String? = loadedModelPath

    override fun generateStream(systemPrompt: String, userPrompt: String): Flow<String> =
        nativeBridge?.generateStream(systemPrompt, userPrompt) ?: emptyFlow()

    fun generateStream(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Double
    ): Flow<String> =
        nativeBridge?.generateStream(systemPrompt, userPrompt, maxTokens, temperature) ?: emptyFlow()

    fun generateChatStream(
        messages: List<ChatTurn>,
        maxTokens: Int,
        temperature: Double
    ): Flow<String> =
        nativeBridge?.generateChatStream(messages, maxTokens, temperature) ?: emptyFlow()
}

class UnconfiguredLocalEmbeddingEngine : LocalEmbeddingEngine {
    override val isReady: Boolean = false
    override suspend fun embed(texts: List<String>): Result<List<FloatArray>> =
        Result.failure(UnsupportedOperationException("On-device embedding runtime is not installed."))
}

class OnDeviceAiEngineAdapter(
    private val runtime: LocalFileOnDeviceRuntime
) : ResearchAiEngine {

    override val label: String
        get() = when (val s = runtime.status.value) {
            is LocalModelStatus.Ready -> s.modelName
            else -> "On-device model"
        }

    override val isPreviewEngine: Boolean = false

    override fun streamAnswer(context: ChatContext): Flow<StreamEvent> = flow {
        when (val status = runtime.status.value) {
            is LocalModelStatus.Ready -> {
                if (!runtime.hasNativeBridge()) {
                    emit(
                        StreamEvent.Failed(
                            "No native runtime is available to execute \"${status.modelName}\"."
                        )
                    )
                    return@flow
                }

                val isMemoryQuestion = isConversationMemoryQuestion(context.question)
                val selectedPassages = if (isMemoryQuestion) {
                    emptyList()
                } else {
                    selectRelevantPassages(
                        question = context.question,
                        sources = context.selectedSources,
                        sourcePages = context.sourcePages,
                        maxPassages = 3,
                        maxCharsPerPassage = 520
                    )
                }

                val citations = selectedPassages.mapIndexed { index, passage ->
                    Citation(
                        index = index + 1,
                        sourceId = passage.source.id,
                        sourceTitle = passage.source.title,
                        pageNumber = passage.page.pageNumber,
                        passage = passage.excerpt
                    )
                }

                val systemPrompt = buildString {
                    append("You are Yggdrasil, a helpful research assistant running on the user's device. ")
                    append("You can read and remember all earlier messages in this conversation above. ")
                    append("Use the prior messages whenever the user refers to what was discussed earlier.")
                    if (citations.isNotEmpty()) {
                        append(" Also use the numbered source passages provided in the latest message and cite them like [1] or [2].")
                    }
                }

                val historyBudget = if (citations.isEmpty()) 4200 else 2800
                val historyTurns = buildHistoryTurns(context.history, maxChars = historyBudget)

                val latestUserMessage = buildString {
                    if (citations.isNotEmpty()) {
                        appendLine("Source Passages:")
                        citations.forEach { citation ->
                            appendLine("[${citation.index}] ${citation.sourceTitle} (p.${citation.pageNumber}):")
                            appendLine(citation.passage)
                            appendLine()
                        }
                    }
                    append(context.question)
                }

                val chatTurns = buildList {
                    add(ChatTurn(role = "system", content = systemPrompt))
                    addAll(historyTurns)
                    add(ChatTurn(role = "user", content = latestUserMessage))
                }

                if (citations.isNotEmpty()) {
                    emit(StreamEvent.CitationsReady(citations))
                }

                val accumulated = StringBuilder()
                try {
                    runtime.generateChatStream(
                        messages = chatTurns,
                        maxTokens = 420,
                        temperature = 0.35
                    ).collect { delta ->
                        accumulated.append(delta)
                        emit(StreamEvent.Token(delta))
                    }
                } catch (t: Throwable) {
                    val msg = t.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "On-device generation failed for ${status.modelName}."
                    emit(StreamEvent.Failed(msg))
                    return@flow
                }

                val finalText = accumulated.toString().trim()
                if (finalText.isEmpty()) {
                    emit(
                        StreamEvent.Failed(
                            "The model returned an empty response. Try asking a shorter question or switching to another model in the Odysseus Cookbook."
                        )
                    )
                    return@flow
                }

                val referencedIndices = CITATION_REGEX.findAll(finalText)
                    .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
                    .toSet()
                val returnedCitations = if (referencedIndices.isNotEmpty()) {
                    citations.filter { it.index in referencedIndices }.ifEmpty { citations }
                } else {
                    citations
                }

                emit(
                    StreamEvent.Completed(
                        fullText = finalText,
                        citations = returnedCitations,
                        isPreview = false,
                        engineLabel = label
                    )
                )
            }
            is LocalModelStatus.NotInstalled -> emit(
                StreamEvent.Failed("No lightweight model is installed yet. Open the Odysseus Cookbook to download and connect one automatically.")
            )
            is LocalModelStatus.Loading -> emit(
                StreamEvent.Failed("On-device model ${status.modelName} is still loading.")
            )
            is LocalModelStatus.Error -> emit(StreamEvent.Failed(status.message))
        }
    }

    override suspend fun generateSummary(
        notebookId: String,
        notebookTitle: String,
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>
    ): Result<SummaryResult> {
        return when (val status = runtime.status.value) {
            is LocalModelStatus.Ready -> {
                if (!runtime.hasNativeBridge()) {
                    return Result.failure(
                        IllegalStateException("No native runtime is available to execute \"${status.modelName}\".")
                    )
                }
                if (sources.isEmpty()) {
                    return Result.failure(
                        IllegalStateException("Import at least one document before generating a summary.")
                    )
                }

                val passages = selectRepresentativePassages(
                    sources = sources,
                    sourcePages = sourcePages,
                    maxPassages = 5,
                    maxCharsPerPassage = 520
                )
                val systemPrompt =
                    "You summarize research documents concisely. " +
                        "Write 2 short overview sentences, then list 3 bullet takeaways starting with '- '."
                val userPrompt = buildString {
                    appendLine("Notebook: $notebookTitle")
                    appendLine("Sources:")
                    passages.forEachIndexed { idx, p ->
                        appendLine("[${idx + 1}] ${p.source.title} (p.${p.page.pageNumber}): ${p.excerpt}")
                    }
                    append("\nProvide the concise overview and 3 key takeaways.")
                }

                runCatching {
                    val output = StringBuilder()
                    runtime.generateStream(
                        systemPrompt = systemPrompt,
                        userPrompt = userPrompt,
                        maxTokens = 320,
                        temperature = 0.25
                    ).collect { delta ->
                        output.append(delta)
                    }
                    val raw = output.toString().trim()
                    require(raw.isNotEmpty()) { "Model returned an empty summary." }

                    val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val bullets = lines
                        .filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
                        .map { it.removePrefix("- ").removePrefix("* ").removePrefix("• ").trim() }
                        .filter { it.isNotEmpty() }
                        .take(5)
                    val overview = lines
                        .filterNot { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
                        .joinToString(" ")
                        .ifBlank { raw }

                    SummaryResult(
                        overview = overview,
                        takeaways = bullets,
                        suggestedQuestions = listOf(
                            "What are the main findings in ${sources.first().title}?",
                            "Which key definitions or terms appear most often?",
                            "Summarize the practical steps or recommendations."
                        ),
                        isPreview = false,
                        engineLabel = label
                    )
                }
            }
            is LocalModelStatus.Loading -> Result.failure(
                IllegalStateException("On-device model ${status.modelName} is still loading.")
            )
            is LocalModelStatus.Error -> Result.failure(IllegalStateException(status.message))
            LocalModelStatus.NotInstalled -> Result.failure(
                IllegalStateException("Download a lightweight model from the Odysseus Cookbook first.")
            )
        }
    }

    private data class RankedPassage(
        val source: SourceDocument,
        val page: SourcePage,
        val excerpt: String,
        val score: Int
    )

    private fun selectRelevantPassages(
        question: String,
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>,
        maxPassages: Int,
        maxCharsPerPassage: Int
    ): List<RankedPassage> {
        val keywords = question.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

        val candidates = mutableListOf<RankedPassage>()
        sources.forEach { source ->
            val pages = sourcePages[source.id].orEmpty()
            pages.forEach { page ->
                val text = page.text.trim()
                if (text.isEmpty()) return@forEach
                val lower = text.lowercase()
                val score = if (keywords.isEmpty()) {
                    1
                } else {
                    keywords.count { kw -> lower.contains(kw) }
                }
                val excerpt = bestExcerpt(text, keywords, maxCharsPerPassage)
                candidates += RankedPassage(source, page, excerpt, score)
            }
        }

        if (candidates.isEmpty()) return emptyList()
        val ranked = candidates.sortedWith(
            compareByDescending<RankedPassage> { it.score }
                .thenBy { it.page.pageNumber }
        )
        return ranked.take(maxPassages)
    }

    private fun selectRepresentativePassages(
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>,
        maxPassages: Int,
        maxCharsPerPassage: Int
    ): List<RankedPassage> {
        val result = mutableListOf<RankedPassage>()
        for (source in sources) {
            val pages = sourcePages[source.id].orEmpty().filter { it.text.isNotBlank() }
            if (pages.isEmpty()) continue
            val first = pages.first()
            result += RankedPassage(source, first, first.text.trim().take(maxCharsPerPassage), 1)
            if (result.size >= maxPassages) break
            if (pages.size > 2) {
                val mid = pages[pages.size / 2]
                result += RankedPassage(source, mid, mid.text.trim().take(maxCharsPerPassage), 1)
                if (result.size >= maxPassages) break
            }
        }
        return result
    }

    private fun bestExcerpt(text: String, keywords: Set<String>, maxChars: Int): String {
        if (text.length <= maxChars || keywords.isEmpty()) {
            return text.take(maxChars).replace(Regex("\\s+"), " ").trim()
        }
        val lower = text.lowercase()
        val firstHit = keywords
            .mapNotNull { kw -> lower.indexOf(kw).takeIf { it >= 0 } }
            .minOrNull() ?: 0
        val start = (firstHit - maxChars / 4).coerceAtLeast(0)
        val end = (start + maxChars).coerceAtMost(text.length)
        return text.substring(start, end).replace(Regex("\\s+"), " ").trim()
    }

    private fun buildHistoryTurns(
        history: List<com.example.domain.model.ChatMessage>,
        maxChars: Int
    ): List<ChatTurn> {
        val valid = history.mapNotNull { msg ->
            val role = when (msg.role) {
                MessageRole.USER -> "user"
                MessageRole.ASSISTANT -> "assistant"
                MessageRole.SYSTEM_ERROR -> return@mapNotNull null
            }
            val text = msg.content.trim()
            if (text.isEmpty() || msg.isStreaming) return@mapNotNull null
            ChatTurn(role = role, content = text.take(800))
        }
        if (valid.isEmpty()) return emptyList()

        // Walk backward from the most recent turn to preserve maximum recent context.
        val selectedReversed = mutableListOf<ChatTurn>()
        var usedChars = 0
        for (turn in valid.asReversed()) {
            if (usedChars + turn.content.length > maxChars && selectedReversed.isNotEmpty()) break
            selectedReversed += turn
            usedChars += turn.content.length
        }
        val ordered = selectedReversed.asReversed().toMutableList()
        // Drop leading assistant turn if truncation split a pair, and merge any adjacent same-role turns.
        while (ordered.isNotEmpty() && ordered.first().role != "user") {
            ordered.removeAt(0)
        }
        val merged = mutableListOf<ChatTurn>()
        for (turn in ordered) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.role == turn.role) {
                merged[merged.lastIndex] = prev.copy(content = "${prev.content}\n\n${turn.content}")
            } else {
                merged += turn
            }
        }
        // Ensure the next user message alternates cleanly with the preceding history turn.
        if (merged.isNotEmpty() && merged.last().role == "user") {
            merged += ChatTurn(role = "assistant", content = "(No reply recorded for that message.)")
        }
        return merged
    }

    private fun isConversationMemoryQuestion(question: String): Boolean {
        val lower = question.lowercase()
        return MEMORY_PHRASES.any { lower.contains(it) }
    }

    private companion object {
        val CITATION_REGEX = Regex("\\[(\\d+)]")
        val MEMORY_PHRASES = listOf(
            "previous", "earlier", "last message", "last question", "what did i",
            "what was my", "my name", "remember", "before that", "we talked",
            "we discussed", "our chat", "our conversation", "past convo", "history",
            "summarize this chat", "summarize our chat", "repeat what"
        )
        val STOP_WORDS = setOf(
            "the", "and", "for", "that", "this", "with", "from", "what", "when", "where",
            "which", "about", "into", "your", "have", "does", "how", "can", "are", "was", "were"
        )
    }
}
