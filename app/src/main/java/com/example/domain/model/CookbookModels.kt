package com.example.domain.model

data class CookbookModel(
    val id: String,
    val name: String,
    val family: String,
    val description: String,
    val format: String,
    val quantization: String,
    val parameterCount: String,
    val sizeBytes: Long,
    val minRamGb: Double,
    val downloadUrl: String,
    val sha256: String? = null,
    val recommended: Boolean = false
)

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(
        val modelId: String,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val bytesPerSecond: Long
    ) : ModelDownloadState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    }
    data class Verifying(val modelId: String) : ModelDownloadState
    data class Installed(val modelId: String, val localPath: String, val sizeBytes: Long) : ModelDownloadState
    data class Failed(val modelId: String, val message: String) : ModelDownloadState
}

data class InstalledModelRecord(
    val id: String,
    val name: String,
    val format: String,
    val quantization: String,
    val parameterCount: String,
    val localPath: String,
    val sizeBytes: Long,
    val downloadedAt: Long
)
