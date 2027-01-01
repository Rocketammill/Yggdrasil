package com.example.di

import android.content.Context
import com.example.data.engine.LlamaCppNativeBridge
import com.example.data.engine.LocalFileOnDeviceRuntime
import com.example.data.engine.LocalPreviewAiEngine
import com.example.data.engine.OdysseusRemoteAiEngine
import com.example.data.engine.OnDeviceAiEngineAdapter
import com.example.data.engine.UnconfiguredLocalEmbeddingEngine
import com.example.data.local.CookbookModelDownloader
import com.example.data.local.DocumentParser
import com.example.data.local.PdfPageRenderer
import com.example.data.local.SettingsDataStore
import com.example.data.local.YggdrasilDatabase
import com.example.data.remote.OdysseusRemoteClient
import com.example.data.repository.AiEngineRouter
import com.example.data.repository.ChatRepository
import com.example.data.repository.CookbookRepository
import com.example.data.repository.NotebookRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.engine.LocalEmbeddingEngine
import com.example.domain.engine.OnDeviceModelRuntime
import com.example.domain.model.EngineSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database = YggdrasilDatabase.getInstance(appContext)
    private val settingsDataStore = SettingsDataStore(appContext)
    private val documentParser = DocumentParser(appContext)
    private val remoteClient = OdysseusRemoteClient()
    private val cookbookModelDownloader = CookbookModelDownloader(appContext)

    val pdfPageRenderer = PdfPageRenderer()
    private val localFileRuntime = LocalFileOnDeviceRuntime(
        nativeBridge = LlamaCppNativeBridge(appContext)
    )
    val onDeviceRuntime: OnDeviceModelRuntime = localFileRuntime
    val localEmbeddingEngine: LocalEmbeddingEngine = UnconfiguredLocalEmbeddingEngine()

    val settingsRepository = SettingsRepository(settingsDataStore, remoteClient)

    val currentSettings: StateFlow<EngineSettings> = settingsRepository.settings.stateIn(
        scope = appScope,
        started = SharingStarted.Eagerly,
        initialValue = EngineSettings()
    )

    val cookbookRepository = CookbookRepository(
        downloader = cookbookModelDownloader,
        remoteClient = remoteClient,
        settingsDataStore = settingsDataStore,
        onDeviceRuntime = onDeviceRuntime
    )

    private val previewEngine = LocalPreviewAiEngine()
    private val remoteEngine = OdysseusRemoteAiEngine(remoteClient) { currentSettings.value }
    private val onDeviceEngine = OnDeviceAiEngineAdapter(localFileRuntime)
    private val engineRouter = AiEngineRouter(previewEngine, remoteEngine, onDeviceEngine)

    val notebookRepository = NotebookRepository(
        notebookDao = database.notebookDao(),
        sourceDao = database.sourceDao(),
        documentParser = documentParser,
        remoteClient = remoteClient
    )

    val chatRepository = ChatRepository(
        chatDao = database.chatDao(),
        notebookDao = database.notebookDao(),
        engineRouter = engineRouter
    )

    init {
        // Automatically reconnect previously downloaded local model on startup
        appScope.launch {
            val saved = settingsDataStore.settings.first()
            if (saved.activeLocalModelPath.isNotBlank()) {
                localFileRuntime.loadModel(saved.activeLocalModelPath)
            }
        }
    }
}
