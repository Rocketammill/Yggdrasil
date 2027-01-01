package com.example.data.repository

import android.net.Uri
import com.example.data.local.CookbookModelDownloader
import com.example.data.local.SettingsDataStore
import com.example.data.remote.CookbookModelDto
import com.example.data.remote.OdysseusRemoteClient
import com.example.domain.engine.OnDeviceModelRuntime
import com.example.domain.model.CookbookModel
import com.example.domain.model.EngineSettings
import com.example.domain.model.InstalledModelRecord
import com.example.domain.model.ModelDownloadState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach

class CookbookRepository(
    private val downloader: CookbookModelDownloader,
    private val remoteClient: OdysseusRemoteClient,
    private val settingsDataStore: SettingsDataStore,
    private val onDeviceRuntime: OnDeviceModelRuntime
) {

    fun deviceRamGb(): Double = downloader.getDeviceRamGb()

    fun availableStorageBytes(): Long = downloader.getAvailableStorageBytes()

    fun installedModels(): List<InstalledModelRecord> = downloader.loadInstalledModels()

    suspend fun fetchCatalogFromServer(settings: EngineSettings): Result<List<CookbookModel>> =
        remoteClient.fetchCookbookModels(settings).map { list -> list.map { it.toDomain() } }

    suspend fun fetchCatalogFromUrl(url: String, apiToken: String): Result<List<CookbookModel>> {
        settingsDataStore.updateCookbookCatalogUrl(url)
        return remoteClient.fetchCookbookFromUrl(url, apiToken).map { list -> list.map { it.toDomain() } }
    }

    suspend fun importCatalogFromUri(uri: Uri): Result<List<CookbookModel>> =
        downloader.parseCatalogFromUri(uri)

    /**
     * Downloads the selected lightweight model with live progress and SHA-256 verification,
     * then automatically loads it into OnDeviceModelRuntime and switches EngineMode to ON_DEVICE.
     */
    fun downloadAndAutoConnect(
        model: CookbookModel,
        apiToken: String
    ): Flow<ModelDownloadState> = downloader.downloadModel(model, apiToken).onEach { state ->
        if (state is ModelDownloadState.Installed) {
            onDeviceRuntime.loadModel(state.localPath)
            settingsDataStore.setActiveLocalModel(
                modelId = model.id,
                modelName = model.name,
                localPath = state.localPath,
                autoSwitchEngine = true
            )
        }
    }

    suspend fun connectInstalledModel(record: InstalledModelRecord): Result<Unit> {
        val result = onDeviceRuntime.loadModel(record.localPath)
        if (result.isSuccess) {
            settingsDataStore.setActiveLocalModel(
                modelId = record.id,
                modelName = record.name,
                localPath = record.localPath,
                autoSwitchEngine = true
            )
        }
        return result
    }

    suspend fun deleteInstalledModel(modelId: String, activeModelPath: String): List<InstalledModelRecord> {
        val target = downloader.findInstalled(modelId)
        val remaining = downloader.deleteInstalled(modelId)
        if (target != null && target.localPath == activeModelPath) {
            onDeviceRuntime.unloadModel()
            settingsDataStore.clearActiveLocalModel()
        }
        return remaining
    }

    suspend fun markPromptSeen() {
        settingsDataStore.markCookbookPromptSeen()
    }

    private fun CookbookModelDto.toDomain(): CookbookModel = CookbookModel(
        id = id,
        name = name,
        family = family,
        description = description,
        format = format,
        quantization = quantization,
        parameterCount = parameterCount,
        sizeBytes = sizeBytes,
        minRamGb = minRamGb,
        downloadUrl = downloadUrl,
        sha256 = sha256,
        recommended = recommended
    )
}
