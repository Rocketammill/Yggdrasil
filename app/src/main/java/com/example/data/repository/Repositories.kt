package com.example.data.repository

import android.net.Uri
import com.example.data.engine.LocalPreviewAiEngine
import com.example.data.engine.OdysseusRemoteAiEngine
import com.example.data.engine.OnDeviceAiEngineAdapter
import com.example.data.local.ChatDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DocumentParser
import com.example.data.local.EntityMappers
import com.example.data.local.EntityMappers.toDomain
import com.example.data.local.NotebookDao
import com.example.data.local.NotebookEntity
import com.example.data.local.SettingsDataStore
import com.example.data.local.SourceDao
import com.example.data.local.SourceEntity
import com.example.data.local.SourcePageEntity
import com.example.data.remote.OdysseusRemoteClient
import com.example.domain.engine.ChatContext
import com.example.domain.engine.ResearchAiEngine
import com.example.domain.engine.StreamEvent
import com.example.domain.model.ChatMessage
import com.example.domain.model.Citation
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.EngineMode
import com.example.domain.model.EngineSettings
import com.example.domain.model.MessageRole
import com.example.domain.model.Notebook
import com.example.domain.model.SourceDocument
import com.example.domain.model.SourcePage
import com.example.domain.model.SummaryResult
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class AiEngineRouter(
    private val previewEngine: LocalPreviewAiEngine,
    private val remoteEngine: OdysseusRemoteAiEngine,
    private val onDeviceEngine: OnDeviceAiEngineAdapter
) {
    fun activeEngine(settings: EngineSettings): ResearchAiEngine = when (settings.engineMode) {
        EngineMode.ODYSSEUS_REMOTE -> remoteEngine
        EngineMode.ON_DEVICE -> onDeviceEngine
        EngineMode.PREVIEW -> previewEngine
    }
}

class NotebookRepository(
    private val notebookDao: NotebookDao,
    private val sourceDao: SourceDao,
    private val documentParser: DocumentParser,
    private val remoteClient: OdysseusRemoteClient
) {
    fun observeNotebooks(): Flow<List<Notebook>> =
        notebookDao.observeAllWithCounts().map { list -> list.map { it.toDomain() } }

    fun observeNotebook(notebookId: String): Flow<Notebook?> =
        notebookDao.observeById(notebookId).map { it?.toDomain() }

    fun observeSources(notebookId: String): Flow<List<SourceDocument>> =
        sourceDao.observeByNotebook(notebookId).map { list -> list.map { it.toDomain() } }

    fun observeSourcePages(sourceId: String): Flow<List<SourcePage>> =
        sourceDao.observePages(sourceId).map { list -> list.map { it.toDomain() } }

    suspend fun getSelectedSourcesWithPages(notebookId: String): Pair<List<SourceDocument>, Map<String, List<SourcePage>>> {
        val sources = sourceDao.getByNotebook(notebookId)
            .map { it.toDomain() }
            .filter { it.isSelectedForChat }
        if (sources.isEmpty()) return emptyList<SourceDocument>() to emptyMap()
        val pages = sourceDao.getPagesForSources(sources.map { it.id })
            .map { it.toDomain() }
            .groupBy { it.sourceId }
        return sources to pages
    }

    suspend fun createNotebook(title: String, description: String, accentIndex: Int): Notebook {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val entity = NotebookEntity(
            id = id,
            title = title.trim(),
            description = description.trim(),
            accentIndex = accentIndex,
            summary = null,
            summaryTakeawaysJson = "[]",
            suggestedQuestionsJson = "[]",
            summaryIsPreview = false,
            remoteId = null,
            createdAt = now,
            updatedAt = now
        )
        notebookDao.upsert(entity)
        return Notebook(
            id = id,
            title = entity.title,
            description = entity.description,
            accentIndex = accentIndex,
            summary = null,
            summaryTakeaways = emptyList(),
            suggestedQuestions = emptyList(),
            summaryIsPreview = false,
            remoteId = null,
            createdAt = now,
            updatedAt = now
        )
    }

    suspend fun renameNotebook(id: String, title: String, description: String) {
        notebookDao.updateMetadata(id, title.trim(), description.trim(), System.currentTimeMillis())
    }

    suspend fun deleteNotebook(id: String) {
        val sources = sourceDao.getByNotebook(id)
        sources.forEach { documentParser.deleteLocalFile(it.localPath) }
        notebookDao.deleteById(id)
    }

    suspend fun importDocument(
        notebookId: String,
        uri: Uri,
        category: com.example.domain.model.SourceCategory = com.example.domain.model.SourceCategory.DOCUMENT,
        settings: EngineSettings? = null
    ): Result<SourceDocument> {
        val parsedResult = documentParser.importFromUri(uri)
        return parsedResult.map { parsed ->
            val now = System.currentTimeMillis()
            val sourceId = UUID.randomUUID().toString()
            val shouldUpload = settings != null &&
                settings.engineMode == EngineMode.ODYSSEUS_REMOTE &&
                settings.serverBaseUrl.isNotBlank()

            val initialSync = if (shouldUpload) {
                com.example.domain.model.RemoteSyncStatus.UPLOADING
            } else {
                com.example.domain.model.RemoteSyncStatus.LOCAL_ONLY
            }

            val entity = SourceEntity(
                id = sourceId,
                notebookId = notebookId,
                title = parsed.title,
                type = parsed.type.name,
                category = category.name,
                localPath = parsed.localPath,
                pageCount = parsed.pageCount,
                sizeBytes = parsed.sizeBytes,
                isSelectedForChat = true,
                remoteId = null,
                syncStatus = initialSync.name,
                extractionNote = parsed.extractionNote,
                importedAt = now
            )
            sourceDao.upsert(entity)
            sourceDao.insertPages(
                parsed.pages.map { page ->
                    SourcePageEntity(
                        id = "${sourceId}_${page.pageNumber}",
                        sourceId = sourceId,
                        pageNumber = page.pageNumber,
                        text = page.text
                    )
                }
            )
            notebookDao.touch(notebookId, now)

            if (shouldUpload && settings != null) {
                val notebookRemoteId = notebookDao.getById(notebookId)?.remoteId ?: notebookId
                val uploadResult = remoteClient.uploadSource(
                    settings = settings,
                    notebookId = notebookRemoteId,
                    file = java.io.File(parsed.localPath),
                    title = parsed.title,
                    mimeType = parsed.type.mimeType
                )
                if (uploadResult.isSuccess) {
                    sourceDao.updateSyncStatus(
                        sourceId = sourceId,
                        syncStatus = com.example.domain.model.RemoteSyncStatus.SYNCED.name
                    )
                } else {
                    sourceDao.updateSyncStatus(
                        sourceId = sourceId,
                        syncStatus = com.example.domain.model.RemoteSyncStatus.FAILED.name,
                        note = "Saved locally · Server upload failed: ${uploadResult.exceptionOrNull()?.localizedMessage ?: "error"}"
                    )
                }
                return@map (sourceDao.getById(sourceId) ?: entity).toDomain()
            }

            entity.toDomain()
        }
    }

    suspend fun uploadSourceToRemote(
        sourceId: String,
        settings: EngineSettings
    ): Result<Unit> {
        val existing = sourceDao.getById(sourceId)
            ?: return Result.failure(IllegalArgumentException("Source not found."))
        if (settings.serverBaseUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Configure your Odysseus server URL in Settings first."))
        }
        sourceDao.updateSyncStatus(sourceId, com.example.domain.model.RemoteSyncStatus.UPLOADING.name)
        val docType = runCatching { com.example.domain.model.DocumentType.valueOf(existing.type) }
            .getOrDefault(com.example.domain.model.DocumentType.PDF)
        val notebookRemoteId = notebookDao.getById(existing.notebookId)?.remoteId ?: existing.notebookId
        val result = remoteClient.uploadSource(
            settings = settings,
            notebookId = notebookRemoteId,
            file = java.io.File(existing.localPath),
            title = existing.title,
            mimeType = docType.mimeType
        )
        if (result.isSuccess) {
            sourceDao.updateSyncStatus(
                sourceId = sourceId,
                syncStatus = com.example.domain.model.RemoteSyncStatus.SYNCED.name,
                note = "Uploaded to Odysseus server."
            )
        } else {
            sourceDao.updateSyncStatus(
                sourceId = sourceId,
                syncStatus = com.example.domain.model.RemoteSyncStatus.FAILED.name,
                note = "Saved locally · Upload failed: ${result.exceptionOrNull()?.localizedMessage ?: "error"}"
            )
        }
        return result
    }

    suspend fun toggleSourceSelected(sourceId: String, selected: Boolean) {
        sourceDao.setSelected(sourceId, selected)
    }

    suspend fun deleteSource(sourceId: String) {
        val existing = sourceDao.getById(sourceId) ?: return
        documentParser.deleteLocalFile(existing.localPath)
        sourceDao.deleteById(sourceId)
        notebookDao.touch(existing.notebookId, System.currentTimeMillis())
    }

    suspend fun saveSummary(notebookId: String, summary: SummaryResult) {
        notebookDao.updateSummary(
            id = notebookId,
            summary = summary.overview,
            takeawaysJson = EntityMappers.encodeStrings(summary.takeaways),
            questionsJson = EntityMappers.encodeStrings(summary.suggestedQuestions),
            isPreview = summary.isPreview,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun syncNotebooksFromRemote(settings: EngineSettings): Result<Int> {
        return remoteClient.fetchNotebooks(settings).map { remoteList ->
            val existingRemoteIds = notebookDao.getAll().mapNotNull { it.remoteId }.toSet()
            var imported = 0
            remoteList.forEachIndexed { idx, dto ->
                if (dto.id !in existingRemoteIds) {
                    val now = dto.updatedAt ?: System.currentTimeMillis()
                    notebookDao.upsert(
                        NotebookEntity(
                            id = UUID.randomUUID().toString(),
                            title = dto.title,
                            description = dto.description,
                            accentIndex = idx % 6,
                            summary = null,
                            summaryTakeawaysJson = "[]",
                            suggestedQuestionsJson = "[]",
                            summaryIsPreview = false,
                            remoteId = dto.id,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    imported++
                }
            }
            imported
        }
    }
}

class ChatRepository(
    private val chatDao: ChatDao,
    private val notebookDao: NotebookDao,
    private val engineRouter: AiEngineRouter
) {
    fun observeMessages(notebookId: String): Flow<List<ChatMessage>> =
        chatDao.observeMessages(notebookId).map { list -> list.map { it.toDomain() } }

    suspend fun saveMessage(
        notebookId: String,
        role: MessageRole,
        content: String,
        citations: List<Citation> = emptyList(),
        isPreviewResponse: Boolean = false,
        engineLabel: String? = null
    ): ChatMessage {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val entity = ChatMessageEntity(
            id = id,
            notebookId = notebookId,
            role = role.name,
            content = content,
            citationsJson = EntityMappers.encodeCitations(citations),
            isPreviewResponse = isPreviewResponse,
            engineLabel = engineLabel,
            createdAt = now
        )
        chatDao.upsert(entity)
        notebookDao.touch(notebookId, now)
        return entity.toDomain()
    }

    suspend fun clearChat(notebookId: String) {
        chatDao.clearNotebookChat(notebookId)
        notebookDao.touch(notebookId, System.currentTimeMillis())
    }

    fun streamAnswer(settings: EngineSettings, context: ChatContext): Flow<StreamEvent> =
        engineRouter.activeEngine(settings).streamAnswer(context)

    suspend fun generateSummary(
        settings: EngineSettings,
        notebookId: String,
        notebookTitle: String,
        sources: List<SourceDocument>,
        sourcePages: Map<String, List<SourcePage>>
    ): Result<SummaryResult> =
        engineRouter.activeEngine(settings).generateSummary(notebookId, notebookTitle, sources, sourcePages)
}

class SettingsRepository(
    private val dataStore: SettingsDataStore,
    private val remoteClient: OdysseusRemoteClient
) {
    val settings: Flow<EngineSettings> = dataStore.settings

    suspend fun setEngineMode(mode: EngineMode) = dataStore.updateEngineMode(mode)

    suspend fun saveServerConfig(baseUrl: String, apiToken: String, modelId: String) =
        dataStore.updateServerConfig(baseUrl, apiToken, modelId)

    suspend fun setTheme(theme: ThemePreference) = dataStore.updateTheme(theme)

    suspend fun testConnection(settings: EngineSettings): ConnectionTestResult {
        val result = remoteClient.testConnection(settings)
        when (result) {
            is ConnectionTestResult.Connected ->
                dataStore.updateHealth("${result.serverName} v${result.version}", result.latencyMs)
            is ConnectionTestResult.Failed ->
                dataStore.updateHealth("Error: ${result.message}", null)
        }
        return result
    }
}
