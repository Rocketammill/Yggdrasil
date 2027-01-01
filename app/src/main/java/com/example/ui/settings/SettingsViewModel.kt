package com.example.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.SettingsRepository
import com.example.domain.engine.OnDeviceModelRuntime
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.EngineMode
import com.example.domain.model.EngineSettings
import com.example.domain.model.LocalModelStatus
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: EngineSettings = EngineSettings(),
    val localModelStatus: LocalModelStatus = LocalModelStatus.NotInstalled,
    val supportedFormats: List<String> = emptyList(),
    val isTestingConnection: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    val statusBanner: String? = null
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    onDeviceRuntime: OnDeviceModelRuntime
) : ViewModel() {

    private val isTesting = MutableStateFlow(false)
    private val testResult = MutableStateFlow<ConnectionTestResult?>(null)
    private val statusBanner = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        onDeviceRuntime.status,
        isTesting,
        testResult,
        statusBanner
    ) { settings, modelStatus, testing, test, banner ->
        SettingsUiState(
            settings = settings,
            localModelStatus = modelStatus,
            supportedFormats = onDeviceRuntime.supportedFormats,
            isTestingConnection = testing,
            testResult = test,
            statusBanner = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(supportedFormats = onDeviceRuntime.supportedFormats)
    )

    fun setEngineMode(mode: EngineMode) {
        viewModelScope.launch {
            settingsRepository.setEngineMode(mode)
        }
    }

    fun saveServerConfig(baseUrl: String, apiToken: String, modelId: String) {
        viewModelScope.launch {
            settingsRepository.saveServerConfig(baseUrl, apiToken, modelId)
            statusBanner.value = "Server configuration saved"
        }
    }

    fun testConnection(baseUrl: String, apiToken: String, modelId: String) {
        viewModelScope.launch {
            isTesting.value = true
            testResult.value = null
            val candidate = uiState.value.settings.copy(
                serverBaseUrl = baseUrl.trim().trimEnd('/'),
                apiToken = apiToken.trim(),
                selectedModelId = modelId.trim()
            )
            settingsRepository.saveServerConfig(baseUrl, apiToken, modelId)
            testResult.value = settingsRepository.testConnection(candidate)
            isTesting.value = false
        }
    }

    fun setTheme(preference: ThemePreference) {
        viewModelScope.launch {
            settingsRepository.setTheme(preference)
        }
    }

    fun consumeBanner() {
        statusBanner.value = null
    }
}
