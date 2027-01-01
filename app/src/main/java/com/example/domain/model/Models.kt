package com.example.domain.model

import com.example.ui.theme.ThemePreference

enum class DocumentType(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF", "pdf", "application/pdf"),
    DOCX("DOCX", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TXT("TXT", "txt", "text/plain"),
    MD("MD", "md", "text/markdown"),
    JSON("JSON", "json", "application/json");

    companion object {
        fun fromMimeOrName(mimeType: String?, fileName: String): DocumentType {
            val lower = fileName.lowercase()
            return when {
                mimeType?.contains("pdf") == true || lower.endsWith(".pdf") -> PDF
                mimeType?.contains("wordprocessingml") == true ||
                    mimeType?.contains("msword") == true ||
                    lower.endsWith(".docx") -> DOCX
                mimeType?.contains("markdown") == true || lower.endsWith(".md") -> MD
                mimeType?.contains("json") == true || lower.endsWith(".json") -> JSON
                else -> TXT
            }
        }
    }
}

enum class SourceCategory(val label: String) {
    DOCUMENT("Document"),
    COOKBOOK("Cookbook")
}

enum class RemoteSyncStatus(val label: String) {
    LOCAL_ONLY("Local"),
    UPLOADING("Uploading…"),
    SYNCED("Uploaded"),
    FAILED("Upload failed")
}

data class CookbookEntry(
    val title: String,
    val pageNumber: Int,
    val snippet: String,
    val details: List<String> = emptyList()
)

enum class EngineMode(val displayName: String, val shortLabel: String) {
    PREVIEW("Preview mode", "Preview"),
    ODYSSEUS_REMOTE("Odysseus Server", "Remote"),
    ON_DEVICE("On-Device Model", "On-device")
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM_ERROR
}

data class Notebook(
    val id: String,
    val title: String,
    val description: String,
    val accentIndex: Int,
    val summary: String?,
    val summaryTakeaways: List<String>,
    val suggestedQuestions: List<String>,
    val summaryIsPreview: Boolean,
    val remoteId: String?,
    val sourceCount: Int = 0,
    val messageCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
)

data class SourceDocument(
    val id: String,
    val notebookId: String,
    val title: String,
    val type: DocumentType,
    val category: SourceCategory = SourceCategory.DOCUMENT,
    val localPath: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val isSelectedForChat: Boolean,
    val remoteId: String?,
    val syncStatus: RemoteSyncStatus = RemoteSyncStatus.LOCAL_ONLY,
    val extractionNote: String?,
    val importedAt: Long
)

data class SourcePage(
    val id: String,
    val sourceId: String,
    val pageNumber: Int,
    val text: String
)

data class Citation(
    val index: Int,
    val sourceId: String,
    val sourceTitle: String,
    val pageNumber: Int,
    val passage: String
)

data class ChatMessage(
    val id: String,
    val notebookId: String,
    val role: MessageRole,
    val content: String,
    val citations: List<Citation>,
    val isStreaming: Boolean = false,
    val isPreviewResponse: Boolean = false,
    val engineLabel: String? = null,
    val createdAt: Long
)

data class SummaryResult(
    val overview: String,
    val takeaways: List<String>,
    val suggestedQuestions: List<String>,
    val isPreview: Boolean,
    val engineLabel: String
)

data class EngineSettings(
    val engineMode: EngineMode = EngineMode.PREVIEW,
    val serverBaseUrl: String = "",
    val apiToken: String = "",
    val selectedModelId: String = "",
    val cookbookCatalogUrl: String = "",
    val activeLocalModelName: String = "",
    val activeLocalModelPath: String = "",
    val hasSeenCookbookPrompt: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val lastHealthStatus: String? = null,
    val lastHealthLatencyMs: Long? = null
)

sealed interface ConnectionTestResult {
    data class Connected(val serverName: String, val version: String, val latencyMs: Long) : ConnectionTestResult
    data class Failed(val message: String) : ConnectionTestResult
}

sealed interface LocalModelStatus {
    data object NotInstalled : LocalModelStatus
    data class Loading(val modelName: String, val progress: Float) : LocalModelStatus
    data class Ready(val modelName: String, val format: String) : LocalModelStatus
    data class Error(val message: String) : LocalModelStatus
}

data class CitedFocus(
    val sourceId: String,
    val pageNumber: Int,
    val passage: String,
    val triggerToken: Long = System.nanoTime()
)
