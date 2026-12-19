package com.ehan.brainplace.llm

import android.content.Context
import android.os.Build
import com.ehan.brainplace.data.model.ModelFormat
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine as LiteRtEngine
import com.google.ai.edge.litertlm.EngineConfig as LiteRtEngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import io.github.fadizg.kmpai.llm.EngineConfig
import io.github.fadizg.kmpai.llm.KvCacheControl
import io.github.fadizg.kmpai.llm.LlmEngine
import io.github.fadizg.kmpai.llm.LlmEngineFactory
import io.github.fadizg.kmpai.llm.SamplingParams
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the single on-device inference runtime: llama.cpp (via kmpai's JNI library)
 * for `.gguf` models and LiteRT-LM for `.litertlm` models. Model loading is serialized
 * with generation through [lock], so switching models never closes a native engine
 * while tokens are still being produced.
 */
class LlamaEngine(private val context: Context) {
    private val lock = Mutex()
    private val cacheDir = File(context.cacheDir, "litertlm")

    @Volatile
    private var llamaEngine: LlmEngine? = null

    @Volatile
    private var liteEngine: LiteRtEngine? = null

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    private var loadedFormat: ModelFormat? = null

    @Volatile
    private var activeModelId: String? = null

    @Volatile
    private var activeConversation: Conversation? = null

    private val _loadedModelId = MutableStateFlow<String?>(null)
    val loadedModelId: StateFlow<String?> = _loadedModelId.asStateFlow()

    private val _loadingModelId = MutableStateFlow<String?>(null)
    val loadingModelId: StateFlow<String?> = _loadingModelId.asStateFlow()

    private val _loadedContextSize = MutableStateFlow(0)
    val loadedContextSize: StateFlow<Int> = _loadedContextSize.asStateFlow()

    private val _runtimeContextSize = MutableStateFlow(0)
    val runtimeContextSize: StateFlow<Int> = _runtimeContextSize.asStateFlow()

    @Volatile
    private var generationJob: Job? = null

    init {
        runCatching { LiteRtEngine.setNativeMinLogSeverity(LogSeverity.ERROR) }
    }

    fun isLoaded(modelId: String, format: ModelFormat, desiredContext: Int): Boolean {
        val engineReady = when (format) {
            ModelFormat.GGUF -> llamaEngine != null
            ModelFormat.LITERTLM -> liteEngine != null
        }
        return engineReady &&
            activeModelId == modelId &&
            loadedFormat == format &&
            _loadedContextSize.value == desiredContext
    }

    suspend fun load(
        modelId: String,
        path: String,
        format: ModelFormat,
        desiredContext: Int,
    ): Result<Int> {
        _loadingModelId.value = modelId
        return try {
            withContext(NonCancellable + Dispatchers.IO) {
                lock.withLock {
                    if (activeModelId == modelId && loadedPath == path &&
                        loadedFormat == format &&
                        _loadedContextSize.value == desiredContext &&
                        ((format == ModelFormat.GGUF && llamaEngine != null) ||
                            (format == ModelFormat.LITERTLM && liteEngine != null))
                    ) {
                        return@withLock Result.success(_runtimeContextSize.value)
                    }
                    closeLocked()
                    val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                    when (format) {
                        ModelFormat.GGUF -> {
                            val config = EngineConfig(
                                contextSize = desiredContext,
                                gpuLayers = 0,
                                threads = threads,
                                mmap = true,
                            )
                            val loaded = LlmEngineFactory().load(path, config)
                            val runtime = minOf(
                                loaded.info.contextSize.takeIf { it > 0 } ?: desiredContext,
                                desiredContext,
                            )
                            llamaEngine = loaded
                            loadedPath = path
                            loadedFormat = format
                            activeModelId = modelId
                            _loadedContextSize.value = desiredContext
                            _runtimeContextSize.value = runtime
                            _loadedModelId.value = modelId
                            Result.success(runtime)
                        }

                        ModelFormat.LITERTLM -> {
                            check(isSupportedAbi()) {
                                "LiteRT-LM requires a 64-bit device (arm64-v8a or x86_64)"
                            }
                            cacheDir.mkdirs()
                            val backends = buildList {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    add(Backend.GPU())
                                }
                                add(Backend.CPU(threadCount = threads))
                            }
                            var initialized: LiteRtEngine? = null
                            var lastError: Throwable? = null
                            for (backend in backends) {
                                val candidate = LiteRtEngine(
                                    LiteRtEngineConfig(
                                        modelPath = path,
                                        backend = backend,
                                        maxNumTokens = desiredContext,
                                        cacheDir = cacheDir.absolutePath,
                                    ),
                                )
                                try {
                                    candidate.initialize()
                                    initialized = candidate
                                    break
                                } catch (t: Throwable) {
                                    lastError = t
                                    runCatching { candidate.close() }
                                }
                            }
                            val loaded = initialized
                                ?: throw (lastError ?: IllegalStateException("Failed to initialize LiteRT-LM"))
                            liteEngine = loaded
                            loadedPath = path
                            loadedFormat = format
                            activeModelId = modelId
                            _loadedContextSize.value = desiredContext
                            _runtimeContextSize.value = desiredContext
                            _loadedModelId.value = modelId
                            Result.success(desiredContext)
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        } finally {
            _loadingModelId.compareAndSet(modelId, null)
        }
    }

    suspend fun unload() {
        stop()
        withContext(NonCancellable + Dispatchers.IO) {
            lock.withLock { closeLocked() }
        }
    }

    /** Cancels token collection and asks LiteRT-LM's native conversation to stop. */
    fun stop() {
        generationJob?.cancel()
        activeConversation?.let { conversation ->
            runCatching { conversation.cancelProcess() }
        }
    }

    /**
     * Streams a completion for a raw GGUF [prompt]. [onToken] is called with each raw
     * token piece. Only one generation may run at a time.
     */
    suspend fun generateGguf(
        modelId: String,
        prompt: String,
        params: SamplingParams,
        onToken: suspend (String) -> Unit,
    ) = withContext(Dispatchers.Default) {
        lock.withLock {
            val active = llamaEngine ?: throw IllegalStateException("No GGUF model loaded")
            check(loadedFormat == ModelFormat.GGUF && activeModelId == modelId) {
                "Active model changed while generating"
            }
            val job = currentCoroutineContext()[Job]
            generationJob = job
            try {
                active.generate(prompt, params).collect { token ->
                    if (currentCoroutineContext().isActive) {
                        onToken(token.text)
                    }
                }
            } catch (e: CancellationException) {
                resetCacheQuietly(active)
                throw e
            } finally {
                if (generationJob === job) generationJob = null
            }
        }
    }

    /**
     * Streams a completion from a LiteRT-LM model. The runtime applies the model's chat
     * template itself, so [history] is passed as structured messages instead of a raw
     * prompt string. A fresh conversation is created per turn for deterministic
     * history handling; [onToken] is called with each incremental text chunk.
     */
    suspend fun generateLiteRt(
        modelId: String,
        systemPrompt: String,
        history: List<PromptTurn>,
        prompt: String,
        temperature: Float,
        topP: Float,
        maxTokens: Int,
        disableThinking: Boolean,
        onToken: suspend (String) -> Unit,
    ) = withContext(Dispatchers.Default) {
        lock.withLock {
            val active = liteEngine ?: throw IllegalStateException("No LiteRT-LM model loaded")
            check(loadedFormat == ModelFormat.LITERTLM && activeModelId == modelId) {
                "Active model changed while generating"
            }
            val job = currentCoroutineContext()[Job]
            generationJob = job
            try {
                val initialMessages = history.mapNotNull { turn ->
                    when {
                        turn.content.isBlank() -> null
                        turn.role == "user" -> Message.user(turn.content)
                        else -> Message.model(turn.content)
                    }
                }
                val extraContext = if (disableThinking) {
                    mapOf("enable_thinking" to false)
                } else {
                    emptyMap()
                }
                val conversation = active.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(systemPrompt),
                        initialMessages = initialMessages,
                        samplerConfig = SamplerConfig(
                            topK = 40,
                            topP = topP.toDouble(),
                            temperature = temperature.toDouble(),
                        ),
                        extraContext = extraContext,
                        prefillPrefaceOnInit = true,
                        maxOutputToken = maxTokens,
                    ),
                )
                activeConversation = conversation
                try {
                    conversation.sendMessageAsync(
                        text = prompt,
                        extraContext = extraContext,
                    ).collect { message ->
                        // LiteRT-LM emits one incremental chunk per callback. Only
                        // visible text is shown; thinking channels are ignored.
                        val text = message.contents.contents
                            .filterIsInstance<Content.Text>()
                            .joinToString("") { it.text }
                        if (text.isNotEmpty() && currentCoroutineContext().isActive) {
                            onToken(text)
                        }
                    }
                } catch (e: CancellationException) {
                    runCatching { conversation.cancelProcess() }
                    throw e
                } finally {
                    if (activeConversation === conversation) activeConversation = null
                    runCatching { conversation.close() }
                }
            } finally {
                if (generationJob === job) generationJob = null
            }
        }
    }

    suspend fun countTokens(prompt: String): Int = withContext(Dispatchers.Default) {
        val active = llamaEngine ?: return@withContext 0
        active.countTokens(prompt)
    }

    private fun isSupportedAbi(): Boolean =
        Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "x86_64" }

    private fun closeLocked() {
        runCatching { activeConversation?.close() }
        activeConversation = null
        val oldLite = liteEngine
        liteEngine = null
        val oldLlama = llamaEngine
        llamaEngine = null
        loadedPath = null
        loadedFormat = null
        activeModelId = null
        _loadedModelId.value = null
        _loadedContextSize.value = 0
        _runtimeContextSize.value = 0
        runCatching { oldLite?.close() }
        runCatching { oldLlama?.close() }
        runCatching { cacheDir.deleteRecursively() }
    }

    private fun resetCacheQuietly(active: LlmEngine) {
        (active as? KvCacheControl)?.let { cache ->
            runCatching { cache.resetKvCache() }
        }
    }
}
