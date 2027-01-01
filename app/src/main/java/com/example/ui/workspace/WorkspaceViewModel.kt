package com.example.ui.workspace

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PdfPageRenderer
import com.example.data.repository.ChatRepository
import com.example.data.repository.NotebookRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.engine.ChatContext
import com.example.domain.engine.StreamEvent
import com.example.domain.model.ChatMessage
import com.example.domain.model.Citation
import com.example.domain.model.CitedFocus
import com.example.domain.model.EngineSettings
import com.example.domain.model.MessageRole
import com.example.domain.model.Notebook
import com.example.domain.model.SourceDocument
import com.example.domain.model.SourcePage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WorkspaceTab(val label: String) {
    SOURCES("Sources"),
    CHAT("Chat"),
    VIEWER("Viewer")
}

data class WorkspaceUiState(
    val notebook: Notebook? = null,
    val sources: List<SourceDocument> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val settings: EngineSettings = EngineSettings(),
    val activeTab: WorkspaceTab = WorkspaceTab.CHAT,
    val isSplitView: Boolean = false,
    val activeSourceId: String? = null,
    val activeSourcePages: List<SourcePage> = emptyList(),
    val activePageNumber: Int = 1,
    val citedFocus: CitedFocus? = null,
    val documentSearchQuery: String = "",
    val showPdfTextOverlay: Boolean = false,
    val isImporting: Boolean = false,
    val isGeneratingSummary: Boolean = false,
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val streamingCitations: List<Citation> = emptyList(),
    val errorMessage: String? = null,
    val snackbarMessage: String? = null
) {
    val activeSource: SourceDocument?
        get() = sources.firstOrNull { it.id == activeSourceId } ?: sources.firstOrNull()

    val selectedSourceCount: Int
        get() = sources.count { it.isSelectedForChat }

    val activePageText: String
        get() = activeSourcePages.firstOrNull { it.pageNumber == activePageNumber }?.text.orEmpty()

    val cookbookEntries: List<com.example.domain.model.CookbookEntry>
        get() = if (activeSource?.category == com.example.domain.model.SourceCategory.COOKBOOK) {
            com.example.data.local.CookbookExtractor.extractEntries(activeSourcePages)
        } else {
            emptyList()
        }
}

private data class LocalUiControls(
    val activeTab: WorkspaceTab = WorkspaceTab.CHAT,
    val isSplitView: Boolean = false,
    val activeSourceId: String? = null,
    val activePageNumber: Int = 1,
    val citedFocus: CitedFocus? = null,
    val documentSearchQuery: String = "",
    val showPdfTextOverlay: Boolean = false,
    val isImporting: Boolean = false,
    val isGeneratingSummary: Boolean = false,
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val streamingCitations: List<Citation> = emptyList(),
    val errorMessage: String? = null,
    val snackbarMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class WorkspaceViewModel(
    private val notebookId: String,
    private val notebookRepository: NotebookRepository,
    private val chatRepository: ChatRepository,
    settingsRepository: SettingsRepository,
    val pdfPageRenderer: PdfPageRenderer
) : ViewModel() {

    private val controls = MutableStateFlow(LocalUiControls())
    private var streamingJob: Job? = null

    private val sourcesFlow = notebookRepository.observeSources(notebookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val activeSourcePagesFlow = combine(sourcesFlow, controls) { sources, ctrl ->
        ctrl.activeSourceId ?: sources.firstOrNull()?.id
    }.flatMapLatest { sourceId ->
        if (sourceId == null) flowOf(emptyList())
        else notebookRepository.observeSourcePages(sourceId)
    }

    val uiState: StateFlow<WorkspaceUiState> = combine(
        notebookRepository.observeNotebook(notebookId),
        sourcesFlow,
        chatRepository.observeMessages(notebookId),
        settingsRepository.settings,
        activeSourcePagesFlow,
        controls
    ) { values: Array<Any?> ->
        val notebook = values[0] as Notebook?
        @Suppress("UNCHECKED_CAST")
        val sources = values[1] as List<SourceDocument>
        @Suppress("UNCHECKED_CAST")
        val messages = values[2] as List<ChatMessage>
        val settings = values[3] as EngineSettings
        @Suppress("UNCHECKED_CAST")
        val pages = values[4] as List<SourcePage>
        val ctrl = values[5] as LocalUiControls

        val resolvedSourceId = ctrl.activeSourceId
            ?.takeIf { id -> sources.any { it.id == id } }
            ?: sources.firstOrNull()?.id

        val maxPage = sources.firstOrNull { it.id == resolvedSourceId }?.pageCount?.coerceAtLeast(1) ?: 1

        WorkspaceUiState(
            notebook = notebook,
            sources = sources,
            messages = messages,
            settings = settings,
            activeTab = ctrl.activeTab,
            isSplitView = ctrl.isSplitView,
            activeSourceId = resolvedSourceId,
            activeSourcePages = pages,
            activePageNumber = ctrl.activePageNumber.coerceIn(1, maxPage),
            citedFocus = ctrl.citedFocus,
            documentSearchQuery = ctrl.documentSearchQuery,
            showPdfTextOverlay = ctrl.showPdfTextOverlay,
            isImporting = ctrl.isImporting,
            isGeneratingSummary = ctrl.isGeneratingSummary,
            isStreaming = ctrl.isStreaming,
            streamingText = ctrl.streamingText,
            streamingCitations = ctrl.streamingCitations,
            errorMessage = ctrl.errorMessage,
            snackbarMessage = ctrl.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WorkspaceUiState()
    )

    fun selectTab(tab: WorkspaceTab) {
        controls.update { it.copy(activeTab = tab) }
    }

    fun toggleSplitView() {
        controls.update { it.copy(isSplitView = !it.isSplitView) }
    }

    fun openSourceInViewer(sourceId: String, pageNumber: Int = 1) {
        controls.update {
            it.copy(
                activeSourceId = sourceId,
                activePageNumber = pageNumber.coerceAtLeast(1),
                citedFocus = null,
                showPdfTextOverlay = false,
                activeTab = WorkspaceTab.VIEWER
            )
        }
    }

    fun selectViewerSource(sourceId: String) {
        controls.update {
            it.copy(
                activeSourceId = sourceId,
                activePageNumber = 1,
                citedFocus = null,
                showPdfTextOverlay = false
            )
        }
    }

    fun setViewerPage(pageNumber: Int) {
        val maxPage = uiState.value.activeSource?.pageCount?.coerceAtLeast(1) ?: 1
        controls.update {
            it.copy(activePageNumber = pageNumber.coerceIn(1, maxPage))
        }
    }

    fun togglePdfTextMode() {
        controls.update { it.copy(showPdfTextOverlay = !it.showPdfTextOverlay) }
    }

    fun updateDocumentSearch(query: String) {
        controls.update { it.copy(documentSearchQuery = query) }
    }

    fun jumpToNextSearchMatch() {
        val query = uiState.value.documentSearchQuery.trim()
        if (query.length < 2) return
        val pages = uiState.value.activeSourcePages
        if (pages.isEmpty()) return
        val current = uiState.value.activePageNumber
        val next = pages.firstOrNull {
            it.pageNumber > current && it.text.contains(query, ignoreCase = true)
        } ?: pages.firstOrNull {
            it.text.contains(query, ignoreCase = true)
        }
        if (next != null) {
            setViewerPage(next.pageNumber)
        } else {
            controls.update { it.copy(snackbarMessage = "No matches for \"$query\" in this document") }
        }
    }

    fun onCitationClicked(citation: Citation) {
        val hasSource = uiState.value.sources.any { it.id == citation.sourceId }
        if (!hasSource) {
            controls.update { it.copy(snackbarMessage = "Cited source is no longer in this notebook") }
            return
        }
        controls.update {
            it.copy(
                activeSourceId = citation.sourceId,
                activePageNumber = citation.pageNumber.coerceAtLeast(1),
                citedFocus = CitedFocus(
                    sourceId = citation.sourceId,
                    pageNumber = citation.pageNumber,
                    passage = citation.passage
                ),
                activeTab = WorkspaceTab.VIEWER
            )
        }
    }

    fun clearCitedFocus() {
        controls.update { it.copy(citedFocus = null) }
    }

    fun importDocuments(
        uris: List<Uri>,
        category: com.example.domain.model.SourceCategory = com.example.domain.model.SourceCategory.DOCUMENT
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            controls.update { it.copy(isImporting = true, errorMessage = null) }
            var successCount = 0
            var syncedCount = 0
            var firstImportedId: String? = null
            var lastError: String? = null
            val currentSettings = uiState.value.settings

            for (uri in uris) {
                notebookRepository.importDocument(notebookId, uri, category, currentSettings)
                    .onSuccess { doc ->
                        successCount++
                        if (doc.syncStatus == com.example.domain.model.RemoteSyncStatus.SYNCED) {
                            syncedCount++
                        }
                        if (firstImportedId == null) firstImportedId = doc.id
                    }
                    .onFailure { err ->
                        lastError = err.localizedMessage ?: "Failed to import document."
                    }
            }

            val label = if (category == com.example.domain.model.SourceCategory.COOKBOOK) {
                if (successCount == 1) "cookbook" else "cookbooks"
            } else {
                if (successCount == 1) "document" else "documents"
            }

            controls.update { current ->
                current.copy(
                    isImporting = false,
                    activeSourceId = current.activeSourceId ?: firstImportedId,
                    snackbarMessage = when {
                        successCount > 0 && lastError == null && syncedCount > 0 ->
                            "Uploaded $syncedCount $label to Odysseus server"
                        successCount > 0 && lastError == null ->
                            "Imported $successCount $label"
                        successCount > 0 ->
                            "Imported $successCount; 1 failed ($lastError)"
                        else -> lastError ?: "Import failed."
                    }
                )
            }
        }
    }

    fun retryUploadSource(sourceId: String) {
        viewModelScope.launch {
            notebookRepository.uploadSourceToRemote(sourceId, uiState.value.settings)
                .onSuccess {
                    controls.update { it.copy(snackbarMessage = "Uploaded source to Odysseus server") }
                }
                .onFailure { err ->
                    controls.update { it.copy(snackbarMessage = err.localizedMessage ?: "Upload failed.") }
                }
        }
    }

    fun toggleSourceSelected(sourceId: String, selected: Boolean) {
        viewModelScope.launch {
            notebookRepository.toggleSourceSelected(sourceId, selected)
        }
    }

    fun deleteSource(sourceId: String) {
        viewModelScope.launch {
            notebookRepository.deleteSource(sourceId)
            controls.update {
                if (it.activeSourceId == sourceId) {
                    it.copy(activeSourceId = null, citedFocus = null, snackbarMessage = "Source removed")
                } else {
                    it.copy(snackbarMessage = "Source removed")
                }
            }
        }
    }

    fun renameNotebook(title: String, description: String) {
        viewModelScope.launch {
            notebookRepository.renameNotebook(notebookId, title, description)
            controls.update { it.copy(snackbarMessage = "Notebook updated") }
        }
    }

    fun generateSummary() {
        val notebook = uiState.value.notebook ?: return
        viewModelScope.launch {
            controls.update { it.copy(isGeneratingSummary = true, errorMessage = null) }
            val (sources, pages) = notebookRepository.getSelectedSourcesWithPages(notebookId)
            if (sources.isEmpty()) {
                controls.update {
                    it.copy(
                        isGeneratingSummary = false,
                        snackbarMessage = "Select or import at least one document first."
                    )
                }
                return@launch
            }
            val result = chatRepository.generateSummary(
                settings = uiState.value.settings,
                notebookId = notebookId,
                notebookTitle = notebook.title,
                sources = sources,
                sourcePages = pages
            )
            result
                .onSuccess { summary ->
                    notebookRepository.saveSummary(notebookId, summary)
                    controls.update {
                        it.copy(
                            isGeneratingSummary = false,
                            snackbarMessage = if (summary.isPreview) {
                                "Preview summary generated"
                            } else {
                                "Summary generated via ${summary.engineLabel}"
                            }
                        )
                    }
                }
                .onFailure { error ->
                    controls.update {
                        it.copy(
                            isGeneratingSummary = false,
                            errorMessage = error.localizedMessage ?: "Failed to generate summary."
                        )
                    }
                }
        }
    }

    fun sendQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        if (question.isEmpty() || uiState.value.isStreaming) return

        streamingJob?.cancel()
        streamingJob = viewModelScope.launch {
            controls.update {
                it.copy(
                    activeTab = WorkspaceTab.CHAT,
                    isStreaming = true,
                    streamingText = "",
                    streamingCitations = emptyList(),
                    errorMessage = null
                )
            }

            val historySnapshot = uiState.value.messages
            chatRepository.saveMessage(
                notebookId = notebookId,
                role = MessageRole.USER,
                content = question
            )

            val (selectedSources, sourcePages) = notebookRepository.getSelectedSourcesWithPages(notebookId)
            val context = ChatContext(
                notebookId = notebookId,
                notebookTitle = uiState.value.notebook?.title ?: "Notebook",
                question = question,
                history = historySnapshot,
                selectedSources = selectedSources,
                sourcePages = sourcePages
            )

            val accumulated = StringBuilder()
            var latestCitations: List<Citation> = emptyList()
            var completed = false

            try {
                chatRepository.streamAnswer(uiState.value.settings, context).collect { event ->
                    when (event) {
                        is StreamEvent.Token -> {
                            accumulated.append(event.delta)
                            controls.update { it.copy(streamingText = accumulated.toString()) }
                        }
                        is StreamEvent.CitationsReady -> {
                            latestCitations = event.citations
                            controls.update { it.copy(streamingCitations = event.citations) }
                        }
                        is StreamEvent.Completed -> {
                            completed = true
                            chatRepository.saveMessage(
                                notebookId = notebookId,
                                role = MessageRole.ASSISTANT,
                                content = event.fullText,
                                citations = event.citations,
                                isPreviewResponse = event.isPreview,
                                engineLabel = event.engineLabel
                            )
                            controls.update {
                                it.copy(
                                    isStreaming = false,
                                    streamingText = "",
                                    streamingCitations = emptyList()
                                )
                            }
                        }
                        is StreamEvent.Failed -> {
                            completed = true
                            chatRepository.saveMessage(
                                notebookId = notebookId,
                                role = MessageRole.SYSTEM_ERROR,
                                content = event.message,
                                isPreviewResponse = false,
                                engineLabel = uiState.value.settings.engineMode.displayName
                            )
                            controls.update {
                                it.copy(
                                    isStreaming = false,
                                    streamingText = "",
                                    streamingCitations = emptyList(),
                                    errorMessage = event.message
                                )
                            }
                        }
                    }
                }
                if (!completed && accumulated.isNotEmpty()) {
                    chatRepository.saveMessage(
                        notebookId = notebookId,
                        role = MessageRole.ASSISTANT,
                        content = accumulated.toString(),
                        citations = latestCitations,
                        isPreviewResponse = uiState.value.settings.engineMode.name == "PREVIEW",
                        engineLabel = uiState.value.settings.engineMode.displayName
                    )
                }
            } catch (_: CancellationException) {
                if (accumulated.isNotEmpty()) {
                    chatRepository.saveMessage(
                        notebookId = notebookId,
                        role = MessageRole.ASSISTANT,
                        content = "${accumulated}\n\n_(Generation stopped)_",
                        citations = latestCitations,
                        isPreviewResponse = uiState.value.settings.engineMode.name == "PREVIEW",
                        engineLabel = uiState.value.settings.engineMode.displayName
                    )
                }
            } finally {
                controls.update {
                    it.copy(
                        isStreaming = false,
                        streamingText = "",
                        streamingCitations = emptyList()
                    )
                }
            }
        }
    }

    fun stopStreaming() {
        streamingJob?.cancel()
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            streamingJob?.cancel()
            chatRepository.clearChat(notebookId)
            controls.update {
                it.copy(
                    isStreaming = false,
                    streamingText = "",
                    streamingCitations = emptyList(),
                    snackbarMessage = "Chat history cleared"
                )
            }
        }
    }

    fun consumeSnackbar() {
        controls.update { it.copy(snackbarMessage = null) }
    }

    fun dismissError() {
        controls.update { it.copy(errorMessage = null) }
    }
}
