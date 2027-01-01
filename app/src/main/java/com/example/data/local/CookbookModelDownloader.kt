package com.example.data.local

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import com.example.data.remote.CookbookCatalogResponseDto
import com.example.domain.model.CookbookModel
import com.example.domain.model.InstalledModelRecord
import com.example.domain.model.ModelDownloadState
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class CookbookModelDownloader(private val context: Context) {

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    private val manifestFile: File
        get() = File(modelsDir, "installed_models.json")

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val installedListAdapter = moshi.adapter<List<InstalledModelRecord>>(
        Types.newParameterizedType(List::class.java, InstalledModelRecord::class.java)
    )

    private val catalogAdapter = moshi.adapter(CookbookCatalogResponseDto::class.java)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getDeviceRamGb(): Double {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return 0.0
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return info.totalMem / (1024.0 * 1024.0 * 1024.0)
    }

    fun getAvailableStorageBytes(): Long = runCatching { modelsDir.usableSpace }.getOrDefault(0L)

    fun loadInstalledModels(): List<InstalledModelRecord> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val raw = manifestFile.readText(Charsets.UTF_8)
            installedListAdapter.fromJson(raw).orEmpty().filter { File(it.localPath).exists() }
        }.getOrDefault(emptyList())
    }

    fun findInstalled(modelId: String): InstalledModelRecord? =
        loadInstalledModels().firstOrNull { it.id == modelId }

    fun deleteInstalled(modelId: String): List<InstalledModelRecord> {
        val current = loadInstalledModels()
        val target = current.firstOrNull { it.id == modelId }
        if (target != null) {
            runCatching {
                val f = File(target.localPath)
                if (f.exists() && f.canonicalPath.startsWith(modelsDir.canonicalPath)) {
                    f.delete()
                }
            }
        }
        val updated = current.filterNot { it.id == modelId }
        saveInstalledModels(updated)
        return updated
    }

    suspend fun parseCatalogFromUri(uri: Uri): Result<List<CookbookModel>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = context.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Unable to open cookbook JSON file.")
            val dto = catalogAdapter.fromJson(json) ?: error("Invalid cookbook catalog JSON format.")
            dto.models.map {
                CookbookModel(
                    id = it.id,
                    name = it.name,
                    family = it.family,
                    description = it.description,
                    format = it.format,
                    quantization = it.quantization,
                    parameterCount = it.parameterCount,
                    sizeBytes = it.sizeBytes,
                    minRamGb = it.minRamGb,
                    downloadUrl = it.downloadUrl,
                    sha256 = it.sha256,
                    recommended = it.recommended
                )
            }
        }
    }

    fun downloadModel(
        model: CookbookModel,
        apiToken: String = ""
    ): Flow<ModelDownloadState> = flow {
        val safeId = model.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val ext = model.format.lowercase().trimStart('.').ifBlank { "gguf" }
        val finalFile = File(modelsDir, "$safeId.$ext")
        val partFile = File(modelsDir, "$safeId.$ext.part")

        if (model.sizeBytes > 0L && getAvailableStorageBytes() < model.sizeBytes) {
            emit(ModelDownloadState.Failed(model.id, "Not enough free storage on this device for ${model.name}."))
            return@flow
        }

        if (!model.downloadUrl.startsWith("http://") && !model.downloadUrl.startsWith("https://")) {
            emit(ModelDownloadState.Failed(model.id, "Invalid download URL for ${model.name}."))
            return@flow
        }

        val requestBuilder = Request.Builder().url(model.downloadUrl).get()
        if (apiToken.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer $apiToken")
        }

        try {
            val response = httpClient.newCall(requestBuilder.build()).execute()
            response.use { res ->
                if (!res.isSuccessful) {
                    emit(ModelDownloadState.Failed(model.id, "Download failed (HTTP ${res.code}: ${res.message})"))
                    return@flow
                }
                val body = res.body ?: run {
                    emit(ModelDownloadState.Failed(model.id, "Server returned an empty file."))
                    return@flow
                }

                val expectedTotal = if (body.contentLength() > 0L) body.contentLength() else model.sizeBytes
                var downloaded = 0L
                val startTimeMs = System.currentTimeMillis()
                var lastEmitMs = 0L

                emit(ModelDownloadState.Downloading(model.id, 0L, expectedTotal, 0L))

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = input.read(buffer)
                        while (read != -1) {
                            currentCoroutineContext().ensureActive()
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 150L) {
                                val elapsedSec = ((now - startTimeMs) / 1000.0).coerceAtLeast(0.1)
                                emit(
                                    ModelDownloadState.Downloading(
                                        modelId = model.id,
                                        bytesDownloaded = downloaded,
                                        totalBytes = expectedTotal,
                                        bytesPerSecond = (downloaded / elapsedSec).toLong()
                                    )
                                )
                                lastEmitMs = now
                            }
                            read = input.read(buffer)
                        }
                        output.flush()
                    }
                }

                // Optional SHA-256 verification when provided by the Odysseus Cookbook
                if (!model.sha256.isNullOrBlank()) {
                    emit(ModelDownloadState.Verifying(model.id))
                    val actualHash = computeSha256(partFile)
                    if (!actualHash.equals(model.sha256.trim(), ignoreCase = true)) {
                        partFile.delete()
                        emit(ModelDownloadState.Failed(model.id, "Checksum verification failed for ${model.name}."))
                        return@flow
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }

                val record = InstalledModelRecord(
                    id = model.id,
                    name = model.name,
                    format = ext,
                    quantization = model.quantization,
                    parameterCount = model.parameterCount,
                    localPath = finalFile.absolutePath,
                    sizeBytes = finalFile.length(),
                    downloadedAt = System.currentTimeMillis()
                )
                val updated = loadInstalledModels().filterNot { it.id == model.id } + record
                saveInstalledModels(updated)

                emit(ModelDownloadState.Installed(model.id, finalFile.absolutePath, finalFile.length()))
            }
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            emit(ModelDownloadState.Failed(model.id, e.localizedMessage ?: "Download failed."))
        }
    }.flowOn(Dispatchers.IO)

    private fun saveInstalledModels(models: List<InstalledModelRecord>) {
        runCatching {
            manifestFile.writeText(installedListAdapter.toJson(models), Charsets.UTF_8)
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            var read = input.read(buffer)
            while (read != -1) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
