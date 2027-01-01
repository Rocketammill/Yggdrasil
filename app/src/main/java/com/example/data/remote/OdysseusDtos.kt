package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class HealthResponseDto(
    @Json(name = "status") val status: String = "ok",
    @Json(name = "service") val service: String = "Odysseus",
    @Json(name = "version") val version: String = "unknown"
)

@JsonClass(generateAdapter = true)
data class NotebookDto(
    @Json(name = "id") val id: String,
    @Json(name = "title") val title: String,
    @Json(name = "description") val description: String = "",
    @Json(name = "updated_at") val updatedAt: Long? = null
)

@JsonClass(generateAdapter = true)
data class CreateNotebookRequestDto(
    @Json(name = "title") val title: String,
    @Json(name = "description") val description: String = ""
)

@JsonClass(generateAdapter = true)
data class ChatHistoryItemDto(
    @Json(name = "role") val role: String,
    @Json(name = "content") val content: String
)

@JsonClass(generateAdapter = true)
data class SourceChunkDto(
    @Json(name = "source_id") val sourceId: String,
    @Json(name = "title") val title: String,
    @Json(name = "page_number") val pageNumber: Int,
    @Json(name = "text") val text: String
)

@JsonClass(generateAdapter = true)
data class ChatStreamRequestDto(
    @Json(name = "question") val question: String,
    @Json(name = "model") val model: String? = null,
    @Json(name = "source_ids") val sourceIds: List<String>,
    @Json(name = "history") val history: List<ChatHistoryItemDto>,
    @Json(name = "context_chunks") val contextChunks: List<SourceChunkDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class CitationDto(
    @Json(name = "index") val index: Int,
    @Json(name = "source_id") val sourceId: String,
    @Json(name = "source_title") val sourceTitle: String,
    @Json(name = "page_number") val pageNumber: Int,
    @Json(name = "passage") val passage: String
)

@JsonClass(generateAdapter = true)
data class SummaryRequestDto(
    @Json(name = "source_ids") val sourceIds: List<String>,
    @Json(name = "model") val model: String? = null,
    @Json(name = "context_chunks") val contextChunks: List<SourceChunkDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SummaryResponseDto(
    @Json(name = "overview") val overview: String,
    @Json(name = "takeaways") val takeaways: List<String> = emptyList(),
    @Json(name = "suggested_questions") val suggestedQuestions: List<String> = emptyList(),
    @Json(name = "model") val model: String? = null
)

@JsonClass(generateAdapter = true)
data class SseEventDto(
    @Json(name = "type") val type: String? = null,
    @Json(name = "delta") val delta: String? = null,
    @Json(name = "text") val text: String? = null,
    @Json(name = "citations") val citations: List<CitationDto>? = null,
    @Json(name = "error") val error: String? = null,
    @Json(name = "model") val model: String? = null
)

@JsonClass(generateAdapter = true)
data class CookbookModelDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "family") val family: String = "",
    @Json(name = "description") val description: String = "",
    @Json(name = "format") val format: String = "gguf",
    @Json(name = "quantization") val quantization: String = "",
    @Json(name = "parameter_count") val parameterCount: String = "",
    @Json(name = "size_bytes") val sizeBytes: Long = 0L,
    @Json(name = "min_ram_gb") val minRamGb: Double = 2.0,
    @Json(name = "download_url") val downloadUrl: String,
    @Json(name = "sha256") val sha256: String? = null,
    @Json(name = "recommended") val recommended: Boolean = false
)

@JsonClass(generateAdapter = true)
data class CookbookCatalogResponseDto(
    @Json(name = "cookbook_version") val cookbookVersion: String = "1.0",
    @Json(name = "models") val models: List<CookbookModelDto> = emptyList()
)
