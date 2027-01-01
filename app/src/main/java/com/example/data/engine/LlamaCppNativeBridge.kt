package com.example.data.engine

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.nehuatl.llamacpp.LlamaAndroid
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real on-device GGUF inference bridge backed by prebuilt llama.cpp binaries
 * (`io.github.ljcamargo:llamacpp-kotlin`) supporting arm64-v8a, armeabi-v7a,
 * x86, and x86_64.
 */
class LlamaCppNativeBridge(
    context: Context
) : NativeInferenceBridge {

    private val contentResolver = context.applicationContext.contentResolver
    private val llama = LlamaAndroid(contentResolver)
    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()

    @Volatile
    private var contextId: Int? = null

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    private var activeTokenSink: ((String) -> Unit)? = null

    init {
        llama.setContextLimit(2)
    }

    override suspend fun load(modelFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            runCatching {
                require(modelFile.exists() && modelFile.length() > 0L) {
                    "Downloaded model file is missing or empty."
                }
                val ext = modelFile.extension.lowercase()
                require(ext == "gguf") {
                    "Only GGUF models are supported by the built-in llama.cpp runtime (got .$ext)."
                }

                // Already loaded with this exact file.
                if (contextId != null && loadedPath == modelFile.absolutePath) {
                    return@runCatching
                }

                // Release any previously active model first to keep memory bounded.
                releaseLocked()

                val modelUri = Uri.fromFile(modelFile)
                val uriString = modelUri.toString()
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)

                var lastFailure: Throwable? = null
                val mmapOptions = listOf(true, false)
                var initializedId: Int? = null

                require(llama.isGGUF(modelUri)) {
                    "Downloaded file is not a valid GGUF model."
                }

                for (useMmap in mmapOptions) {
                    val result = runCatching {
                        val pfd = contentResolver.openFileDescriptor(modelUri, "r")
                            ?: throw IllegalStateException("Cannot open model file descriptor.")
                        // llama.cpp takes ownership of model_fd (via fdopen/close);
                        // detachFd() transfers ownership away from ParcelFileDescriptor
                        // to prevent Android fdsan SIGABRT on native close.
                        val detachedFd = pfd.detachFd()
                        val params = mapOf<String, Any>(
                            "model" to uriString,
                            "model_fd" to detachedFd,
                            "n_ctx" to DEFAULT_CONTEXT_SIZE,
                            "n_batch" to DEFAULT_BATCH_SIZE,
                            "n_threads" to threads,
                            "n_gpu_layers" to 0,
                            "use_mmap" to useMmap,
                            "use_mlock" to false
                        )
                        val response = llama.startEngine(params) { token ->
                            if (token.isNotEmpty()) {
                                activeTokenSink?.invoke(token)
                            }
                        }
                        val id = (response?.get("contextId") as? Number)?.toInt()
                            ?: throw IllegalStateException("llama.cpp did not return a context ID.")
                        id
                    }
                    result.onSuccess { id ->
                        initializedId = id
                    }.onFailure { err ->
                        lastFailure = err
                        Log.w(TAG, "startEngine failed with use_mmap=$useMmap: ${err.message}")
                    }
                    if (initializedId != null) break
                }

                val finalId = initializedId
                    ?: throw (lastFailure ?: IllegalStateException("Failed to initialize llama.cpp model."))

                contextId = finalId
                loadedPath = modelFile.absolutePath
            }
        }
    }

    override suspend fun unload() = withContext(Dispatchers.IO) {
        stateMutex.withLock {
            releaseLocked()
        }
    }

    private fun releaseLocked() {
        val id = contextId
        activeTokenSink = null
        contextId = null
        loadedPath = null
        if (id != null) {
            runCatching { llama.releaseContext(id) }
                .onFailure { Log.w(TAG, "releaseContext failed: ${it.message}") }
        }
    }

    override fun generateStream(
        systemPrompt: String,
        userPrompt: String
    ): Flow<String> = generateStream(
        systemPrompt = systemPrompt,
        userPrompt = userPrompt,
        maxTokens = DEFAULT_MAX_TOKENS,
        temperature = DEFAULT_TEMPERATURE
    )

    override fun generateStream(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Double
    ): Flow<String> = generateChatStream(
        messages = listOf(
            ChatTurn(role = "system", content = systemPrompt),
            ChatTurn(role = "user", content = userPrompt)
        ),
        maxTokens = maxTokens,
        temperature = temperature
    )

    override fun generateChatStream(
        messages: List<ChatTurn>,
        maxTokens: Int,
        temperature: Double
    ): Flow<String> = channelFlow {
        val id = contextId
            ?: throw IllegalStateException("No local GGUF model is loaded in memory yet.")

        val emittedAny = AtomicBoolean(false)
        val stopWords = STOP_TOKENS

        val job = bridgeScope.launch {
            stateMutex.withLock {
                val activeId = contextId
                if (activeId != id) {
                    close(IllegalStateException("Local model was unloaded before generation started."))
                    return@withLock
                }

                activeTokenSink = { delta ->
                    val cleaned = stripTrailingStopMarkers(delta, stopWords)
                    if (cleaned.isNotEmpty()) {
                        emittedAny.set(true)
                        trySend(cleaned)
                    }
                }

                try {
                    val llamaMessages = messages.map { turn ->
                        mapOf("role" to turn.role, "content" to turn.content)
                    }
                    val formattedPrompt = runCatching {
                        llama.getFormattedChat(activeId, llamaMessages, "").firstOrNull()
                    }.getOrNull().takeUnless { it.isNullOrBlank() }
                        ?: buildChatMlFallback(messages)

                    val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
                    val params = mapOf<String, Any>(
                        "prompt" to formattedPrompt,
                        "n_threads" to threads,
                        "n_predict" to maxTokens,
                        "temperature" to temperature,
                        "top_k" to 40,
                        "top_p" to 0.9,
                        "min_p" to 0.05,
                        "penalty_repeat" to 1.12,
                        "stop" to stopWords,
                        "emit_partial_completion" to true
                    )

                    val result = llama.launchCompletion(activeId, params)
                    val error = result?.get("error") as? String
                    if (!error.isNullOrBlank()) {
                        close(IllegalStateException(error))
                        return@withLock
                    }

                    if (!emittedAny.get()) {
                        val fallbackText = (result?.get("text") as? String).orEmpty()
                        val cleaned = stripTrailingStopMarkers(fallbackText, stopWords).trim()
                        if (cleaned.isNotEmpty()) {
                            trySend(cleaned)
                        }
                    }
                    close()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "On-device generation error", t)
                    close(t)
                } finally {
                    activeTokenSink = null
                }
            }
        }

        awaitClose {
            activeTokenSink = null
            val activeId = contextId
            if (activeId != null && job.isActive) {
                bridgeScope.launch {
                    runCatching { llama.stopCompletion(activeId) }
                }
            }
            job.cancel()
        }
    }

    private fun buildChatMlFallback(messages: List<ChatTurn>): String =
        buildString {
            messages.forEach { turn ->
                append("<|im_start|>")
                append(turn.role)
                append('\n')
                append(turn.content.trim())
                append("\n<|im_end|>\n")
            }
            append("<|im_start|>assistant\n")
        }

    private fun stripTrailingStopMarkers(text: String, stopTokens: List<String>): String {
        var out = text
        for (token in stopTokens) {
            if (out.contains(token)) {
                out = out.replace(token, "")
            }
        }
        return out
    }

    private companion object {
        const val TAG = "LlamaCppNativeBridge"
        const val DEFAULT_CONTEXT_SIZE = 3072
        const val DEFAULT_BATCH_SIZE = 512
        const val DEFAULT_MAX_TOKENS = 420
        const val DEFAULT_TEMPERATURE = 0.35

        val STOP_TOKENS = listOf(
            "<|im_end|>",
            "<|im_start|>",
            "<|eot_id|>",
            "<|end_of_text|>",
            "</s>"
        )
    }
}
