package com.example.data.remote

import android.os.SystemClock
import com.example.domain.engine.StreamEvent
import com.example.domain.model.Citation
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.EngineSettings
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class OdysseusRemoteClient {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val sseAdapter = moshi.adapter(SseEventDto::class.java)
    private val chatRequestAdapter = moshi.adapter(ChatStreamRequestDto::class.java)

    private fun normalizeBaseUrl(raw: String): Result<String> {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL is not configured. Open Settings to connect your Odysseus backend."))
        }
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("Server URL must start with http:// or https://"))
        }
        return Result.success("$trimmed/")
    }

    private fun buildHttpClient(apiToken: String): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val builder = chain.request().newBuilder()
                    .header("Accept", "application/json")
                if (apiToken.isNotBlank()) {
                    builder.header("Authorization", "Bearer $apiToken")
                }
                chain.proceed(builder.build())
            }
            .build()

    private fun buildService(settings: EngineSettings): Result<OdysseusApiService> =
        normalizeBaseUrl(settings.serverBaseUrl).map { baseUrl ->
            Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(buildHttpClient(settings.apiToken))
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(OdysseusApiService::class.java)
        }

    suspend fun testConnection(settings: EngineSettings): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val service = buildService(settings).getOrElse { error ->
                return@withContext ConnectionTestResult.Failed(error.message ?: "Invalid server URL.")
            }
            val start = SystemClock.elapsedRealtime()
            try {
                val response = service.health()
                val elapsed = SystemClock.elapsedRealtime() - start
                if (response.isSuccessful) {
                    val body = response.body()
                    ConnectionTestResult.Connected(
                        serverName = body?.service ?: "Odysseus",
                        version = body?.version ?: "1.0",
                        latencyMs = elapsed
                    )
                } else {
                    ConnectionTestResult.Failed("Server returned HTTP ${response.code()} (${response.message()})")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ConnectionTestResult.Failed(e.localizedMessage ?: "Unable to reach Odysseus server.")
            }
        }

    suspend fun fetchNotebooks(settings: EngineSettings): Result<List<NotebookDto>> =
        withContext(Dispatchers.IO) {
            val service = buildService(settings).getOrElse { return@withContext Result.failure(it) }
            runCatching {
                val response = service.listNotebooks()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code()}: ${response.message()}")
                }
                response.body().orEmpty()
            }
        }

    suspend fun uploadSource(
        settings: EngineSettings,
        notebookId: String,
        file: File,
        title: String,
        mimeType: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val service = buildService(settings).getOrElse { return@withContext Result.failure(it) }
        runCatching {
            val body = file.asRequestBody(mimeType.toMediaType())
            val part = MultipartBody.Part.createFormData("file", file.name, body)
            val titlePart = title.toRequestBody("text/plain".toMediaType())
            val response = service.uploadSource(notebookId, part, titlePart)
            if (!response.isSuccessful) {
                error("Upload failed (HTTP ${response.code()})")
            }
        }
    }

    suspend fun fetchCookbookModels(settings: EngineSettings): Result<List<CookbookModelDto>> =
        withContext(Dispatchers.IO) {
            val service = buildService(settings).getOrElse { return@withContext Result.failure(it) }
            runCatching {
                val response = service.fetchCookbookModels()
                if (!response.isSuccessful) {
                    error("Cookbook fetch failed (HTTP ${response.code()}: ${response.message()})")
                }
                response.body()?.models.orEmpty()
            }
        }

    suspend fun fetchCookbookFromUrl(catalogUrl: String, apiToken: String = ""): Result<List<CookbookModelDto>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = catalogUrl.trim()
                require(trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    "Catalog URL must start with http:// or https://"
                }
                val client = buildHttpClient(apiToken)
                val req = Request.Builder().url(trimmed).get().build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        error("HTTP ${res.code}: ${res.message}")
                    }
                    val json = res.body?.string().orEmpty()
                    val adapter = moshi.adapter(CookbookCatalogResponseDto::class.java)
                    adapter.fromJson(json)?.models.orEmpty()
                }
            }
        }

    suspend fun generateSummary(
        settings: EngineSettings,
        notebookId: String,
        request: SummaryRequestDto
    ): Result<SummaryResponseDto> = withContext(Dispatchers.IO) {
        val service = buildService(settings).getOrElse { return@withContext Result.failure(it) }
        runCatching {
            val response = service.generateSummary(notebookId, request)
            if (!response.isSuccessful) {
                error("Summary failed (HTTP ${response.code()}: ${response.message()})")
            }
            response.body() ?: error("Odysseus server returned an empty summary.")
        }
    }

    fun streamChat(
        settings: EngineSettings,
        notebookId: String,
        request: ChatStreamRequestDto
    ): Flow<StreamEvent> = flow {
        val baseUrl = normalizeBaseUrl(settings.serverBaseUrl).getOrElse {
            emit(StreamEvent.Failed(it.message ?: "Server URL is not configured."))
            return@flow
        }

        val jsonPayload = chatRequestAdapter.toJson(request)
        val httpRequestBuilder = Request.Builder()
            .url("${baseUrl}api/notebooks/$notebookId/chat/stream")
            .header("Accept", "text/event-stream")
            .post(jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        if (settings.apiToken.isNotBlank()) {
            httpRequestBuilder.header("Authorization", "Bearer ${settings.apiToken}")
        }

        val client = buildHttpClient(settings.apiToken)
        try {
            val response = client.newCall(httpRequestBuilder.build()).execute()
            response.use { res ->
                if (!res.isSuccessful) {
                    emit(StreamEvent.Failed("Odysseus server returned HTTP ${res.code}: ${res.message}"))
                    return@flow
                }
                val body = res.body ?: run {
                    emit(StreamEvent.Failed("Odysseus server returned an empty stream."))
                    return@flow
                }

                val accumulated = StringBuilder()
                val citations = mutableListOf<Citation>()
                var modelLabel = settings.selectedModelId.ifBlank { "Odysseus Server" }

                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        currentCoroutineContext().ensureActive()
                        if (line.startsWith("data:")) {
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]") break
                            if (data.isNotEmpty()) {
                                val parsed = runCatching { sseAdapter.fromJson(data) }.getOrNull()
                                if (parsed != null) {
                                    parsed.model?.takeIf { it.isNotBlank() }?.let { modelLabel = it }
                                    when {
                                        !parsed.error.isNullOrBlank() -> {
                                            emit(StreamEvent.Failed(parsed.error))
                                            return@flow
                                        }
                                        parsed.citations != null -> {
                                            val mapped = parsed.citations.map {
                                                Citation(
                                                    index = it.index,
                                                    sourceId = it.sourceId,
                                                    sourceTitle = it.sourceTitle,
                                                    pageNumber = it.pageNumber,
                                                    passage = it.passage
                                                )
                                            }
                                            citations.clear()
                                            citations.addAll(mapped)
                                            emit(StreamEvent.CitationsReady(mapped))
                                        }
                                        else -> {
                                            val delta = parsed.delta ?: parsed.text
                                            if (!delta.isNullOrEmpty()) {
                                                accumulated.append(delta)
                                                emit(StreamEvent.Token(delta))
                                            }
                                        }
                                    }
                                } else {
                                    // Plain text SSE fallback
                                    accumulated.append(data)
                                    emit(StreamEvent.Token(data))
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }

                emit(
                    StreamEvent.Completed(
                        fullText = accumulated.toString().ifBlank { "No answer text returned by server." },
                        citations = citations.toList(),
                        isPreview = false,
                        engineLabel = modelLabel
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(StreamEvent.Failed(e.localizedMessage ?: "Failed to stream from Odysseus server."))
        }
    }.flowOn(Dispatchers.IO)
}
