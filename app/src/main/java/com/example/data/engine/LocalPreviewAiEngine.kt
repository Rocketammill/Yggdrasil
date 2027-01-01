package com.example.data.engine

import com.example.domain.engine.ChatContext
import com.example.domain.engine.ResearchAiEngine
import com.example.domain.engine.StreamEvent
import com.example.domain.model.Citation
import com.example.domain.model.SourceDocument
import com.example.domain.model.SourcePage
import com.example.domain.model.SummaryResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Placeholder preview engine used when Firebase AI Logic is disabled and no
 * self-hosted Odysseus server URL is configured. Clearly labels all output as
 * preview responses while pulling real excerpts and page numbers from imported
 * documents so citations and side-by-side viewing can be exercised.
 */
class LocalPreviewAiEngine : ResearchAiEngine {

    override val label: String = "Preview mode"
    override val isPreviewEngine: Boolean = true

    private data class ScoredPassage(
        val source: SourceDocument,
        val page: SourcePage,
        val snippet: String,
        val score: Int
    )

    override fun streamAnswer(context: ChatContext): Flow<StreamEvent> = flow {
        if (context.selectedSources.isEmpty()) {
            val message = "[Preview response] Select or import at least one PDF, DOCX, or TXT source in this notebook so I can attach page citations.\n\n" +
                "Live AI answers require either a connected self-hosted Odysseus server (Settings) or Firebase AI Logic."
            emit(StreamEvent.Completed(message, emptyList(), isPreview = true, engineLabel = label))
            return@flow
        }

        val matches = rankPassages(context.question, context.selectedSources, context.sourcePages, limit = 3)
        val citations = matches.mapIndexed { idx, item ->
            Citation(
                index = idx + 1,
                sourceId = item.source.id,
                sourceTitle = item.source.title,
                pageNumber = item.page.pageNumber,
                passage = item.snippet
            )
        }

        emit(StreamEvent.CitationsReady(citations))

        val body = buildString {
            append("**Preview response** — live AI generation requires a self-hosted Odysseus server (configure in Settings) or Firebase AI Logic.\n\n")
            if (citations.isEmpty()) {
                append("No readable text passages matched your query inside the selected sources yet.")
            } else {
                append("Based on the imported passages matching \"")
                append(context.question.trim().take(80))
                append("\", here are the most relevant excerpts:\n\n")
                citations.forEachIndexed { idx, cite ->
                    val shortQuote = cite.passage.replace('\n', ' ').trim().take(210)
                    append("• From **")
                    append(cite.sourceTitle)
                    append("**: \"")
                    append(shortQuote)
                    if (cite.passage.length > 210) append("…")
                    append("\" [")
                    append(idx + 1)
                    append("]\n\n")
                }
                append("Tap any citation badge to jump directly to that exact page and highlighted passage in the Document Viewer.")
            }
        }

        val chunks = body.chunked(26)
        val builder = StringBuilder()
        for (chunk in chunks) {
            builder.append(chunk)
            emit(StreamEvent.Token(chunk))
            delay(18L)
        }

        emit(
            StreamEvent.Completed(
                fullText = builder.toString(),
                citations = citations,
                isPreview = true,
                engineLabel = label
            )
        )
    }

    override suspend fun generateSummary(
        notebookId: String,
        notebookTitle: String,
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>
    ): Result<SummaryResult> = runCatching {
        if (sources.isEmpty()) {
            error("Import at least one document before generating a summary.")
        }
        val totalPages = sources.sumOf { it.pageCount }
        val takeaways = sources.take(4).map { source ->
            val firstExcerpt = sourcePages[source.id]
                ?.firstOrNull()
                ?.text
                ?.replace('\n', ' ')
                ?.trim()
                ?.take(120)
                .orEmpty()
            if (firstExcerpt.isNotBlank()) {
                "${source.title} (${source.pageCount}p): $firstExcerpt…"
            } else {
                "${source.title} (${source.type.label}, ${source.pageCount} pages)"
            }
        }
        val firstDoc = sources.first().title
        SummaryResult(
            overview = "[Preview summary] \"$notebookTitle\" currently indexes ${sources.size} source${if (sources.size == 1) "" else "s"} across $totalPages page${if (totalPages == 1) "" else "s"}. Connect a self-hosted Odysseus server in Settings (or enable Firebase) to generate live synthesized summaries.",
            takeaways = takeaways,
            suggestedQuestions = listOf(
                "What are the main findings in $firstDoc?",
                "Compare key claims across all selected sources",
                "Highlight open questions or limitations"
            ),
            isPreview = true,
            engineLabel = label
        )
    }

    private fun rankPassages(
        question: String,
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>,
        limit: Int
    ): List<ScoredPassage> {
        val stopWords = setOf(
            "the", "and", "for", "with", "that", "this", "from", "what", "when", "where",
            "which", "about", "into", "your", "have", "does", "are", "how", "why", "can"
        )
        val keywords = question.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in stopWords }
            .distinct()

        val candidates = mutableListOf<ScoredPassage>()
        for (source in sources) {
            val pages = sourcePages[source.id].orEmpty()
            for (page in pages) {
                val paragraphs = page.text
                    .split(Regex("\\n{2,}"))
                    .map { it.trim() }
                    .filter { it.length >= 24 }
                val units = if (paragraphs.isEmpty()) listOf(page.text.trim()) else paragraphs
                for (unit in units) {
                    if (unit.isBlank()) continue
                    val lower = unit.lowercase()
                    val score = if (keywords.isEmpty()) {
                        1
                    } else {
                        keywords.sumOf { kw ->
                            if (lower.contains(kw)) 2 + Regex(Regex.escape(kw)).findAll(lower).count() else 0
                        }
                    }
                    if (score > 0) {
                        candidates.add(
                            ScoredPassage(
                                source = source,
                                page = page,
                                snippet = unit.take(360).trim(),
                                score = score
                            )
                        )
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            // Fall back to opening passage of each source so user can still verify citation jump UI.
            return sources.take(limit).mapNotNull { source ->
                val page = sourcePages[source.id]?.firstOrNull() ?: return@mapNotNull null
                ScoredPassage(
                    source = source,
                    page = page,
                    snippet = page.text.take(300).trim(),
                    score = 1
                )
            }
        }

        return candidates
            .sortedByDescending { it.score }
            .distinctBy { "${it.source.id}:${it.page.pageNumber}" }
            .take(limit)
    }
}
