package com.ehan.brainplace.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ehan.brainplace.BrainPlaceApp
import com.ehan.brainplace.data.db.ChatMessageEntity
import com.ehan.brainplace.data.db.ChatSessionEntity
import com.ehan.brainplace.data.db.ModelEntity
import com.ehan.brainplace.data.model.GgufChatFormat
import com.ehan.brainplace.data.model.GgufMetadataReader
import com.ehan.brainplace.data.model.ModelFormat
import com.ehan.brainplace.data.model.ModelManager
import com.ehan.brainplace.llm.PromptFormatter
import com.ehan.brainplace.llm.PromptTurn
import com.ehan.brainplace.llm.ThinkingStripper
import com.ehan.brainplace.ui.defaultSystemPrompt
import io.github.fadizg.kmpai.llm.SamplingParams
import java.io.FileNotFoundException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ChatError { NO_MODEL, FILE_MISSING, MODEL_LOAD, PROMPT_TOO_LONG, GENERATION }

data class ChatUiState(
    val sessions: List<ChatSessionEntity> = emptyList(),
    val currentSessionId: String? = null,
    val messages: List<ChatMessageEntity> = emptyList(),
    val streamingText: String? = null,
    val activeModel: ModelEntity? = null,
    val loadedModelId: String? = null,
    val loadingModelId: String? = null,
    val input: String = "",
    val error: ChatError? = null,
) {
    val isGenerating: Boolean get() = streamingText != null
    val modelLoaded: Boolean get() = activeModel != null && loadedModelId == activeModel.id
    val modelLoading: Boolean get() = activeModel != null && loadingModelId == activeModel.id
}

private class ChatFailure(val error: ChatError) : Exception()

private data class SessionState(
    val sessions: List<ChatSessionEntity>,
    val currentSessionId: String?,
    val messages: List<ChatMessageEntity>,
    val streamingText: String?,
    val input: String,
    val error: ChatError?,
)

private data class ModelState(
    val activeModel: ModelEntity?,
    val loadedModelId: String?,
    val loadingModelId: String?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BrainPlaceApp
    private val container = app.container
    private val dao = container.database.dao()

    private val currentSessionId = MutableStateFlow<String?>(null)
    private val streamingText = MutableStateFlow<String?>(null)
    private val input = MutableStateFlow("")
    private val error = MutableStateFlow<ChatError?>(null)
    private var generationJob: Job? = null
    private var generationCounter = 0

    private val sessions: StateFlow<List<ChatSessionEntity>> = dao.sessions()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val messages: StateFlow<List<ChatMessageEntity>> = currentSessionId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else dao.messages(id)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val sessionState = combine(sessions, currentSessionId, messages, streamingText) { s, id, m, stream ->
        Quad(s, id, m, stream)
    }.combine(combine(input, error) { i, e -> i to e }) { quad, inputError ->
        SessionState(
            sessions = quad.first,
            currentSessionId = quad.second,
            messages = quad.third,
            streamingText = quad.fourth,
            input = inputError.first,
            error = inputError.second,
        )
    }

    private val modelState = combine(
        container.modelManager.activeModel,
        container.engine.loadedModelId,
        container.engine.loadingModelId,
    ) { active, loaded, loading ->
        ModelState(active, loaded, loading)
    }

    val uiState: StateFlow<ChatUiState> = combine(sessionState, modelState) { session, model ->
        ChatUiState(
            sessions = session.sessions,
            currentSessionId = session.currentSessionId,
            messages = session.messages,
            streamingText = session.streamingText,
            activeModel = model.activeModel,
            loadedModelId = model.loadedModelId,
            loadingModelId = model.loadingModelId,
            input = session.input,
            error = session.error,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatUiState())

    fun updateInput(value: String) {
        input.value = value.take(MAX_INPUT_CHARS)
    }

    fun send() {
        val text = input.value.trim()
        if (text.isEmpty() || streamingText.value != null) return
        val model = container.modelManager.activeModel.value
        if (model == null) {
            error.value = ChatError.NO_MODEL
            return
        }
        input.value = ""
        startGeneration(prompt = text, insertUser = true, isRetry = false, model = model)
    }

    fun retryLast() {
        if (streamingText.value != null) return
        val model = container.modelManager.activeModel.value
        if (model == null) {
            error.value = ChatError.NO_MODEL
            return
        }
        if (currentSessionId.value == null) return
        startGeneration(prompt = "", insertUser = false, isRetry = true, model = model)
    }

    fun stopGeneration() {
        generationCounter++
        generationJob?.cancel()
        generationJob = null
        container.engine.stop()
        streamingText.value = null
    }

    private fun startGeneration(prompt: String, insertUser: Boolean, isRetry: Boolean, model: ModelEntity) {
        val myGeneration = ++generationCounter
        error.value = null
        streamingText.value = ""
        generationJob = viewModelScope.launch {
            runGeneration(myGeneration, model, prompt, insertUser, isRetry)
        }
    }

    private suspend fun runGeneration(
        myGeneration: Int,
        model: ModelEntity,
        initialPrompt: String,
        insertUser: Boolean,
        isRetry: Boolean,
    ) {
        fun setStream(value: String?) {
            if (generationCounter == myGeneration) streamingText.value = value
        }
        val visible = StringBuilder()
        val modelFormat = formatOf(model)
        var ggufFormat = ggufFormatOf(model)
        var sessionId: String? = null
        try {
            val existingId = currentSessionId.value
            var prior = if (existingId != null) {
                dao.messagesOnce(existingId).filter { !it.isError }
            } else {
                emptyList()
            }
            var prompt = initialPrompt
            var addUser = insertUser
            if (isRetry) {
                val lastUserIndex = prior.indexOfLast { it.role == "user" }
                if (lastUserIndex < 0 || existingId == null) {
                    setStream(null)
                    return
                }
                val lastUser = prior[lastUserIndex]
                prior = prior.subList(0, lastUserIndex)
                prompt = lastUser.content
                addUser = false
                dao.deleteMessagesAfter(existingId, lastUser.id)
            }
            val sid = existingId ?: UUID.randomUUID().toString().also { newId ->
                val now = System.currentTimeMillis()
                dao.insertSession(ChatSessionEntity(newId, makeTitle(prompt), now, now))
                if (generationCounter == myGeneration) currentSessionId.value = newId
            }
            sessionId = sid
            val now = System.currentTimeMillis()
            if (addUser) {
                dao.insertMessage(
                    ChatMessageEntity(
                        sessionId = sid,
                        role = "user",
                        content = prompt,
                        createdAt = now,
                    ),
                )
            }
            dao.touchSession(sid, now)

            val runtimeContext = container.modelManager.ensureLoaded(model).getOrElse { err ->
                throw ChatFailure(
                    if (err is FileNotFoundException) ChatError.FILE_MISSING else ChatError.MODEL_LOAD,
                )
            }
            ggufFormat = ggufFormatOf(model)
            val settings = container.settings.settings.first()
            val systemPrompt = settings.systemPrompt.ifBlank {
                defaultSystemPrompt(getApplication(), settings.language)
            }
            var turns = prior
                .filter { it.content.isNotBlank() }
                .map { PromptTurn(it.role, it.content) }
                .dropWhile { it.role != "user" }
            val stripper = ThinkingStripper()

            val finalText = when (modelFormat) {
                ModelFormat.GGUF -> {
                    var promptText: String
                    var promptTokens: Int
                    while (true) {
                        val candidate = PromptFormatter.format(
                            format = ggufFormat,
                            systemPrompt = systemPrompt,
                            history = turns,
                            prompt = prompt,
                            disableThinking = model.disableThinking,
                        )
                        val tokens = container.engine.countTokens(candidate)
                        if (tokens <= ModelManager.MAX_PREFILL_TOKENS) {
                            promptText = candidate
                            promptTokens = tokens
                            break
                        }
                        if (turns.isEmpty()) throw ChatFailure(ChatError.PROMPT_TOO_LONG)
                        turns = turns.drop(1).dropWhile { it.role != "user" }
                    }

                    val outputRoom = runtimeContext - promptTokens - 16
                    if (outputRoom < 32) throw ChatFailure(ChatError.PROMPT_TOO_LONG)
                    val maxTokens = minOf(
                        settings.maxTokens,
                        outputRoom,
                        ModelManager.MAX_OUTPUT_TOKENS,
                    ).coerceAtLeast(16)

                    val params = SamplingParams(
                        maxTokens = maxTokens,
                        temperature = settings.temperature,
                        topP = settings.topP,
                        topK = 40,
                        repeatPenalty = 1.1f,
                        stop = PromptFormatter.stopSequences(ggufFormat),
                    )
                    container.engine.generateGguf(model.id, promptText, params) { token ->
                        val cleaned = stripper.feed(token)
                        if (cleaned.isNotEmpty()) {
                            visible.append(cleaned)
                            setStream(visible.toString())
                        }
                    }
                    val tail = stripper.finish()
                    if (tail.isNotEmpty()) {
                        visible.append(tail)
                        setStream(visible.toString())
                    }
                    val cleanedText = PromptFormatter.clean(visible.toString(), ggufFormat)
                    if (cleanedText.isBlank()) throw ChatFailure(ChatError.GENERATION)
                    cleanedText
                }

                ModelFormat.LITERTLM -> {
                    // LiteRT-LM applies the chat template itself. Trim the history
                    // conservatively by characters so prompt + persona + history fit.
                    val maxChars = if (runtimeContext >= 4096) 8000 else 4000
                    val historyBudget = maxChars - systemPrompt.length - prompt.length
                    if (historyBudget < 0) throw ChatFailure(ChatError.PROMPT_TOO_LONG)
                    turns = trimHistory(turns, historyBudget)
                    val maxTokens = minOf(
                        settings.maxTokens,
                        ModelManager.MAX_OUTPUT_TOKENS,
                    ).coerceAtLeast(16)
                    container.engine.generateLiteRt(
                        modelId = model.id,
                        systemPrompt = systemPrompt,
                        history = turns,
                        prompt = prompt,
                        temperature = settings.temperature,
                        topP = settings.topP,
                        maxTokens = maxTokens,
                        disableThinking = model.disableThinking,
                    ) { token ->
                        val cleaned = stripper.feed(token)
                        if (cleaned.isNotEmpty()) {
                            visible.append(cleaned)
                            setStream(visible.toString())
                        }
                    }
                    val tail = stripper.finish()
                    if (tail.isNotEmpty()) {
                        visible.append(tail)
                        setStream(visible.toString())
                    }
                    val cleanedText = visible.toString()
                    if (cleanedText.isBlank()) throw ChatFailure(ChatError.GENERATION)
                    cleanedText
                }
            }
            dao.insertMessage(
                ChatMessageEntity(
                    sessionId = sid,
                    role = "assistant",
                    content = finalText,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            dao.touchSession(sid, System.currentTimeMillis())
        } catch (e: CancellationException) {
            val partial = when (modelFormat) {
                ModelFormat.GGUF -> PromptFormatter.clean(visible.toString(), ggufFormat)
                ModelFormat.LITERTLM -> visible.toString()
            }
            val sid = sessionId
            if (partial.isNotBlank() && sid != null) {
                withContext(NonCancellable) {
                    runCatching {
                        dao.insertMessage(
                            ChatMessageEntity(
                                sessionId = sid,
                                role = "assistant",
                                content = partial,
                                createdAt = System.currentTimeMillis(),
                            ),
                        )
                        dao.touchSession(sid, System.currentTimeMillis())
                    }
                }
            }
            throw e
        } catch (e: ChatFailure) {
            if (generationCounter == myGeneration) error.value = e.error
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (generationCounter == myGeneration) error.value = ChatError.GENERATION
        } finally {
            if (generationCounter == myGeneration) {
                streamingText.value = null
                generationJob = null
            }
        }
    }

    fun clearError() {
        error.value = null
    }

    fun newChat() {
        openSession(null)
    }

    fun openSession(sessionId: String?) {
        if (sessionId == currentSessionId.value) return
        stopGeneration()
        error.value = null
        currentSessionId.value = sessionId
    }

    fun renameSession(sessionId: String, newTitle: String) {
        val title = newTitle.trim().replace(Regex("\\s+"), " ")
        if (title.isEmpty()) return
        viewModelScope.launch {
            dao.renameSession(sessionId, title.take(80), System.currentTimeMillis())
        }
    }

    fun deleteSession(sessionId: String) {
        if (sessionId == currentSessionId.value) {
            stopGeneration()
            currentSessionId.value = null
            error.value = null
        }
        viewModelScope.launch {
            dao.deleteMessages(sessionId)
            dao.deleteSession(sessionId)
        }
    }

    fun clearAllChats() {
        stopGeneration()
        currentSessionId.value = null
        error.value = null
        viewModelScope.launch {
            dao.clearMessages()
            dao.clearSessions()
        }
    }

    private fun makeTitle(prompt: String): String {
        val clean = prompt.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return "Chat"
        return if (clean.length <= 48) clean else clean.take(48).trimEnd() + "…"
    }

    private fun formatOf(model: ModelEntity): ModelFormat =
        ModelFormat.fromStored(model.format)

    private fun ggufFormatOf(model: ModelEntity): GgufChatFormat {
        val stored = model.chatFormat?.let { name ->
            runCatching { GgufChatFormat.valueOf(name) }.getOrNull()
        }
        return stored ?: GgufMetadataReader.detectChatFormat(model.architecture, null)
    }

    private fun trimHistory(history: List<PromptTurn>, maxChars: Int): List<PromptTurn> {
        if (maxChars <= 0) return emptyList()
        var total = 0
        val kept = ArrayDeque<PromptTurn>()
        for (turn in history.asReversed()) {
            if (turn.content.isBlank()) continue
            if (total + turn.content.length > maxChars) break
            total += turn.content.length
            kept.addFirst(turn)
        }
        while (kept.isNotEmpty() && kept.first().role != "user") {
            kept.removeFirst()
        }
        return kept.toList()
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        private const val MAX_INPUT_CHARS = 8000
    }
}
