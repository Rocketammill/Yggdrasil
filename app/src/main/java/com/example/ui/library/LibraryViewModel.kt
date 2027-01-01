package com.example.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.NotebookRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.model.EngineSettings
import com.example.domain.model.Notebook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val notebooks: List<Notebook> = emptyList(),
    val filteredNotebooks: List<Notebook> = emptyList(),
    val searchQuery: String = "",
    val settings: EngineSettings = EngineSettings(),
    val totalSources: Int = 0,
    val totalMessages: Int = 0,
    val isSyncing: Boolean = false,
    val snackbarMessage: String? = null
)

class LibraryViewModel(
    private val notebookRepository: NotebookRepository,
    settingsRepository: SettingsRepository,
    private val cookbookRepository: com.example.data.repository.CookbookRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isSyncing = MutableStateFlow(false)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryUiState> = combine(
        notebookRepository.observeNotebooks(),
        searchQuery,
        settingsRepository.settings,
        isSyncing,
        snackbarMessage
    ) { notebooks, query, settings, syncing, snack ->
        val filtered = if (query.isBlank()) {
            notebooks
        } else {
            val q = query.trim().lowercase()
            notebooks.filter {
                it.title.lowercase().contains(q) || it.description.lowercase().contains(q)
            }
        }
        LibraryUiState(
            notebooks = notebooks,
            filteredNotebooks = filtered,
            searchQuery = query,
            settings = settings,
            totalSources = notebooks.sumOf { it.sourceCount },
            totalMessages = notebooks.sumOf { it.messageCount },
            isSyncing = syncing,
            snackbarMessage = snack
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState()
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun createNotebook(
        title: String,
        description: String,
        accentIndex: Int,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val created = notebookRepository.createNotebook(title, description, accentIndex)
                onCreated(created.id)
            } catch (e: Exception) {
                snackbarMessage.value = e.localizedMessage ?: "Could not create notebook."
            }
        }
    }

    fun renameNotebook(id: String, title: String, description: String) {
        viewModelScope.launch {
            try {
                notebookRepository.renameNotebook(id, title, description)
            } catch (e: Exception) {
                snackbarMessage.value = e.localizedMessage ?: "Could not update notebook."
            }
        }
    }

    fun deleteNotebook(id: String) {
        viewModelScope.launch {
            try {
                notebookRepository.deleteNotebook(id)
                snackbarMessage.value = "Notebook deleted"
            } catch (e: Exception) {
                snackbarMessage.value = e.localizedMessage ?: "Could not delete notebook."
            }
        }
    }

    fun syncFromOdysseus() {
        val settings = uiState.value.settings
        if (settings.serverBaseUrl.isBlank()) {
            snackbarMessage.value = "Add your Odysseus server URL in Settings first."
            return
        }
        viewModelScope.launch {
            isSyncing.value = true
            notebookRepository.syncNotebooksFromRemote(settings)
                .onSuccess { count ->
                    snackbarMessage.value = if (count > 0) {
                        "Synced $count new notebook${if (count == 1) "" else "s"} from Odysseus"
                    } else {
                        "All notebooks are already up to date"
                    }
                }
                .onFailure { error ->
                    snackbarMessage.value = error.localizedMessage ?: "Sync failed."
                }
            isSyncing.value = false
        }
    }

    fun quickImportIntoNewNotebook(
        uris: List<android.net.Uri>,
        category: com.example.domain.model.SourceCategory,
        onCreated: (String) -> Unit
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isSyncing.value = true
            val accent = if (category == com.example.domain.model.SourceCategory.COOKBOOK) 1 else 0
            val defaultTitle = if (category == com.example.domain.model.SourceCategory.COOKBOOK) {
                "New Cookbook"
            } else {
                "Imported PDF"
            }
            val desc = if (category == com.example.domain.model.SourceCategory.COOKBOOK) {
                "Cookbook collection & guided notes"
            } else {
                "Uploaded PDF research notebook"
            }
            try {
                val notebook = notebookRepository.createNotebook(defaultTitle, desc, accent)
                var firstTitle: String? = null
                var importedCount = 0
                val settings = uiState.value.settings
                for (uri in uris) {
                    notebookRepository.importDocument(notebook.id, uri, category, settings)
                        .onSuccess { doc ->
                            importedCount++
                            if (firstTitle == null) firstTitle = doc.title
                        }
                        .onFailure { err ->
                            snackbarMessage.value = err.localizedMessage ?: "Failed to upload file."
                        }
                }
                if (importedCount > 0) {
                    val finalTitle = if (importedCount == 1) {
                        firstTitle ?: defaultTitle
                    } else {
                        "${firstTitle ?: defaultTitle} +${importedCount - 1}"
                    }
                    notebookRepository.renameNotebook(notebook.id, finalTitle, desc)
                    onCreated(notebook.id)
                } else {
                    notebookRepository.deleteNotebook(notebook.id)
                }
            } catch (e: Exception) {
                snackbarMessage.value = e.localizedMessage ?: "Upload failed."
            } finally {
                isSyncing.value = false
            }
        }
    }

    fun dismissCookbookPrompt() {
        viewModelScope.launch {
            cookbookRepository.markPromptSeen()
        }
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }
}
