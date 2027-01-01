package com.example.ui.cookbook

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.CookbookRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.engine.OnDeviceModelRuntime
import com.example.domain.model.CookbookModel
import com.example.domain.model.EngineSettings
import com.example.domain.model.InstalledModelRecord
import com.example.domain.model.LocalModelStatus
import com.example.domain.model.ModelDownloadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CookbookUiState(
    val settings: EngineSettings = EngineSettings(),
    val localModelStatus: LocalModelStatus = LocalModelStatus.NotInstalled,
    val deviceRamGb: Double = 0.0,
    val availableStorageBytes: Long = 0L,
    val catalog: List<CookbookModel> = emptyList(),
    val installedModels: List<InstalledModelRecord> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogSourceLabel: String? = null,
    val catalogError: String? = null,
    val downloadStates: Map<String, ModelDownloadState> = emptyMap(),
    val snackbarMessage: String? = null
)

private data class CookbookLocalState(
    val catalog: List<CookbookModel> = emptyList(),
    val installedModels: List<InstalledModelRecord> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogSourceLabel: String? = null,
    val catalogError: String? = null,
    val downloadStates: Map<String, ModelDownloadState> = emptyMap(),
    val snackbarMessage: String? = null,
    val availableStorageBytes: Long = 0L
)

class CookbookViewModel(
    private val cookbookRepository: CookbookRepository,
    settingsRepository: SettingsRepository,
    onDeviceRuntime: OnDeviceModelRuntime
) : ViewModel() {

    private val deviceRamGb: Double = cookbookRepository.deviceRamGb()
    private val downloadJobs = mutableMapOf<String, Job>()

    private val localState = MutableStateFlow(
        CookbookLocalState(
            catalog = com.example.data.local.OdysseusCookbookDefaults.lightweightModels,
            catalogSourceLabel = "Built-in Odysseus Cookbook",
            installedModels = cookbookRepository.installedModels(),
            availableStorageBytes = cookbookRepository.availableStorageBytes()
        )
    )

    val uiState: StateFlow<CookbookUiState> = combine(
        settingsRepository.settings,
        onDeviceRuntime.status,
        localState
    ) { settings, modelStatus, local ->
        CookbookUiState(
            settings = settings,
            localModelStatus = modelStatus,
            deviceRamGb = deviceRamGb,
            availableStorageBytes = local.availableStorageBytes,
            catalog = local.catalog,
            installedModels = local.installedModels,
            isLoadingCatalog = local.isLoadingCatalog,
            catalogSourceLabel = local.catalogSourceLabel,
            catalogError = local.catalogError,
            downloadStates = local.downloadStates,
            snackbarMessage = local.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CookbookUiState(
            deviceRamGb = deviceRamGb,
            availableStorageBytes = cookbookRepository.availableStorageBytes(),
            catalog = com.example.data.local.OdysseusCookbookDefaults.lightweightModels,
            catalogSourceLabel = "Built-in Odysseus Cookbook",
            installedModels = cookbookRepository.installedModels()
        )
    )

    init {
        viewModelScope.launch {
            cookbookRepository.markPromptSeen()
        }
        // Silently refresh from a configured Odysseus server while keeping the built-in list visible
        if (uiState.value.settings.serverBaseUrl.isNotBlank()) {
            fetchFromServer(silentFallback = true)
        }
    }

    fun fetchFromServer(silentFallback: Boolean = false) {
        val settings = uiState.value.settings
        if (settings.serverBaseUrl.isBlank()) {
            localState.update {
                it.copy(
                    catalog = com.example.data.local.OdysseusCookbookDefaults.lightweightModels,
                    catalogSourceLabel = "Built-in Odysseus Cookbook",
                    catalogError = null
                )
            }
            return
        }
        viewModelScope.launch {
            localState.update { it.copy(isLoadingCatalog = true, catalogError = null) }
            cookbookRepository.fetchCatalogFromServer(settings)
                .onSuccess { models ->
                    if (models.isNotEmpty()) {
                        localState.update {
                            it.copy(
                                isLoadingCatalog = false,
                                catalog = models,
                                catalogSourceLabel = "Odysseus server (${settings.serverBaseUrl})",
                                catalogError = null
                            )
                        }
                    } else {
                        localState.update {
                            it.copy(
                                isLoadingCatalog = false,
                                catalogSourceLabel = "Built-in Odysseus Cookbook",
                                catalogError = null
                            )
                        }
                    }
                }
                .onFailure { err ->
                    localState.update {
                        it.copy(
                            isLoadingCatalog = false,
                            catalogError = if (silentFallback) null else err.localizedMessage
                        )
                    }
                }
        }
    }

    fun fetchFromCustomUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            localState.update { it.copy(isLoadingCatalog = true, catalogError = null) }
            cookbookRepository.fetchCatalogFromUrl(trimmed, uiState.value.settings.apiToken)
                .onSuccess { models ->
                    localState.update {
                        it.copy(
                            isLoadingCatalog = false,
                            catalog = models,
                            catalogSourceLabel = trimmed,
                            catalogError = if (models.isEmpty()) "Catalog URL returned zero models." else null
                        )
                    }
                }
                .onFailure { err ->
                    localState.update {
                        it.copy(
                            isLoadingCatalog = false,
                            catalogError = err.localizedMessage ?: "Failed to load catalog URL."
                        )
                    }
                }
        }
    }

    fun importCatalogFile(uri: Uri) {
        viewModelScope.launch {
            localState.update { it.copy(isLoadingCatalog = true, catalogError = null) }
            cookbookRepository.importCatalogFromUri(uri)
                .onSuccess { models ->
                    localState.update {
                        it.copy(
                            isLoadingCatalog = false,
                            catalog = models,
                            catalogSourceLabel = "Local Cookbook JSON",
                            catalogError = if (models.isEmpty()) "JSON file contains no models." else null
                        )
                    }
                }
                .onFailure { err ->
                    localState.update {
                        it.copy(
                            isLoadingCatalog = false,
                            catalogError = err.localizedMessage ?: "Could not read cookbook JSON."
                        )
                    }
                }
        }
    }

    fun downloadAndConnect(model: CookbookModel) {
        if (downloadJobs[model.id]?.isActive == true) return
        val job = viewModelScope.launch {
            try {
                cookbookRepository.downloadAndAutoConnect(model, uiState.value.settings.apiToken)
                    .collect { state ->
                        localState.update { current ->
                            current.copy(
                                downloadStates = current.downloadStates + (model.id to state)
                            )
                        }
                        if (state is ModelDownloadState.Installed) {
                            localState.update { current ->
                                current.copy(
                                    installedModels = cookbookRepository.installedModels(),
                                    availableStorageBytes = cookbookRepository.availableStorageBytes(),
                                    snackbarMessage = "Downloaded and connected ${model.name}"
                                )
                            }
                        } else if (state is ModelDownloadState.Failed) {
                            localState.update { current ->
                                current.copy(snackbarMessage = state.message)
                            }
                        }
                    }
            } catch (_: CancellationException) {
                localState.update { current ->
                    current.copy(
                        downloadStates = current.downloadStates - model.id,
                        snackbarMessage = "Download cancelled"
                    )
                }
            } finally {
                downloadJobs.remove(model.id)
            }
        }
        downloadJobs[model.id] = job
    }

    fun cancelDownload(modelId: String) {
        downloadJobs[modelId]?.cancel()
    }

    fun connectInstalled(record: InstalledModelRecord) {
        viewModelScope.launch {
            cookbookRepository.connectInstalledModel(record)
                .onSuccess {
                    localState.update {
                        it.copy(snackbarMessage = "Connected ${record.name}")
                    }
                }
                .onFailure { err ->
                    localState.update {
                        it.copy(snackbarMessage = err.localizedMessage ?: "Could not connect model.")
                    }
                }
        }
    }

    fun deleteInstalled(record: InstalledModelRecord) {
        viewModelScope.launch {
            val remaining = cookbookRepository.deleteInstalledModel(
                modelId = record.id,
                activeModelPath = uiState.value.settings.activeLocalModelPath
            )
            localState.update {
                it.copy(
                    installedModels = remaining,
                    availableStorageBytes = cookbookRepository.availableStorageBytes(),
                    downloadStates = it.downloadStates - record.id,
                    snackbarMessage = "Removed ${record.name}"
                )
            }
        }
    }

    fun consumeSnackbar() {
        localState.update { it.copy(snackbarMessage = null) }
    }
}
