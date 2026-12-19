package com.ehan.brainplace.data.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ehan.brainplace.data.db.BrainPlaceDao
import com.ehan.brainplace.data.db.ModelEntity
import com.ehan.brainplace.data.download.DownloadPhase
import com.ehan.brainplace.data.download.DownloadState
import com.ehan.brainplace.data.download.ModelDownloadManager
import com.ehan.brainplace.data.settings.SettingsRepository
import com.ehan.brainplace.llm.LlamaEngine
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single source of truth for model files: catalog downloads, URL downloads, local
 * imports, the active/loaded model, and the native inference engine.
 */
class ModelManager(
    private val context: Context,
    private val dao: BrainPlaceDao,
    private val settings: SettingsRepository,
    private val downloads: ModelDownloadManager,
    val engine: LlamaEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settingsFlow = settings.settings

    val models: StateFlow<List<ModelEntity>> = dao.models()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val activeModel: StateFlow<ModelEntity?> = combine(models, settings.settings) { list, prefs ->
        list.firstOrNull { it.id == prefs.activeModelId }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _downloadStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()

    private val _failedDownloads = MutableStateFlow<Set<String>>(emptySet())
    val failedDownloads: StateFlow<Set<String>> = _failedDownloads.asStateFlow()

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    init {
        scope.launch {
            models.collectLatest { list ->
                val pending = list.filter { it.downloadId != null }
                if (pending.isEmpty()) return@collectLatest
                while (isActive) {
                    var settled = true
                    for (model in pending) {
                        val downloadId = model.downloadId ?: continue
                        val state = downloads.query(downloadId)
                        when {
                            state == null ||
                                state.phase == DownloadPhase.FAILED ||
                                state.phase == DownloadPhase.MISSING -> {
                                markDownloadFailed(model)
                            }
                            state.phase == DownloadPhase.SUCCESSFUL -> {
                                finishDownload(model, state)
                            }
                            else -> {
                                settled = false
                                _downloadStates.update { it + (model.id to state) }
                            }
                        }
                        if (!isActive) break
                    }
                    if (settled) break
                    delay(500)
                }
            }
        }
    }

    fun modelFile(model: ModelEntity): File = downloads.fileFor(model.fileName)

    private suspend fun finishDownload(model: ModelEntity, state: DownloadState) {
        val file = modelFile(model)
        if (!file.exists() || file.length() <= 0L) {
            markDownloadFailed(model)
            return
        }
        val detected = GgufMetadataReader.detectFormat(file)
        if (detected == null) {
            markDownloadFailed(model)
            return
        }
        var updated = model.copy(
            sizeBytes = file.length(),
            downloadId = null,
            format = detected.name,
        )
        updated = enrichFromMetadata(updated, file, detected)
        runCatching { dao.upsertModel(updated) }
        _downloadStates.update { it + (model.id to state.copy(phase = DownloadPhase.SUCCESSFUL)) }
    }

    private suspend fun markDownloadFailed(model: ModelEntity) {
        runCatching {
            dao.setDownloadId(model.id, null)
        }
        runCatching { modelFile(model).delete() }
        _downloadStates.update { it + (model.id to DownloadState(DownloadPhase.FAILED)) }
        _failedDownloads.update { it + model.id }
    }

    private fun enrichFromMetadata(
        model: ModelEntity,
        file: File,
        format: ModelFormat,
    ): ModelEntity {
        if (format == ModelFormat.LITERTLM) {
            val isQwen = model.disableThinking ||
                model.fileName.contains("qwen", ignoreCase = true) ||
                model.displayName.contains("qwen", ignoreCase = true)
            return model.copy(
                format = format.name,
                disableThinking = isQwen,
            )
        }
        return runCatching {
            val info = GgufMetadataReader.read(file)
            model.copy(
                format = format.name,
                architecture = info.architecture ?: model.architecture,
                chatFormat = info.chatFormat.name,
                disableThinking = model.disableThinking ||
                    info.architecture.orEmpty().startsWith("qwen3"),
            )
        }.getOrDefault(model.copy(format = format.name))
    }

    private fun CatalogModel.toEntity(downloadId: Long? = null) = ModelEntity(
        id = id,
        displayName = displayName,
        fileName = fileName,
        sizeBytes = sizeBytes,
        sourceUrl = downloadUrl,
        isCustom = false,
        format = format.name,
        architecture = null,
        chatFormat = if (format == ModelFormat.GGUF) GgufChatFormat.CHATML.name else null,
        disableThinking = disableThinking,
        minRamGb = minRamGb,
        descriptionEn = descriptionEn,
        descriptionId = descriptionId,
        license = license,
        addedAt = System.currentTimeMillis(),
        downloadId = downloadId,
    )

    suspend fun startCatalogDownload(catalog: CatalogModel): Result<Unit> = runCatching {
        val existing = dao.model(catalog.id)
        if (existing != null && modelFile(existing).exists()) return@runCatching
        val base = existing ?: catalog.toEntity()
        enqueue(base, catalog.downloadUrl)
    }

    private suspend fun enqueue(model: ModelEntity, url: String) {
        val file = downloads.fileFor(model.fileName)
        if (file.exists()) file.delete()
        val downloadId = downloads.enqueue(url, model.fileName, "Brain Place: ${model.displayName}")
        dao.upsertModel(model.copy(downloadId = downloadId))
        _failedDownloads.update { it - model.id }
        _downloadStates.update { it + (model.id to DownloadState(DownloadPhase.PENDING)) }
    }

    suspend fun addFromUrl(rawUrl: String, preferredName: String?): Result<Unit> = runCatching {
        val url = ModelDownloadManager.normalizeHuggingFaceUrl(rawUrl.trim())
        if (!url.startsWith("https://")) throw IllegalArgumentException("Only https links are supported")
        val desired = ModelDownloadManager.fileNameFromUrl(url)
            ?: throw IllegalArgumentException("URL must point to a .gguf or .litertlm file")
        val format = ModelFormat.fromFileName(desired)
            ?: throw IllegalArgumentException("URL must point to a .gguf or .litertlm file")
        val existingNames = (dao.modelsOnce().map { it.fileName } + listFiles()).toSet()
        val fileName = ModelDownloadManager.uniqueFileName(desired) { it in existingNames }
        val defaultName = desired.substringBeforeLast('.', desired)
        val displayName = preferredName?.trim()?.takeIf { it.isNotEmpty() } ?: defaultName
        val isQwen = displayName.contains("qwen", ignoreCase = true) ||
            desired.contains("qwen", ignoreCase = true)
        val entity = ModelEntity(
            id = "custom-" + UUID.randomUUID(),
            displayName = displayName,
            fileName = fileName,
            sizeBytes = 0L,
            sourceUrl = url,
            isCustom = true,
            format = format.name,
            architecture = null,
            chatFormat = if (format == ModelFormat.GGUF) GgufChatFormat.CHATML.name else null,
            disableThinking = format == ModelFormat.LITERTLM && isQwen,
            minRamGb = 4,
            descriptionEn = null,
            descriptionId = null,
            license = null,
            addedAt = System.currentTimeMillis(),
            downloadId = null,
        )
        try {
            enqueue(entity, url)
        } catch (t: Throwable) {
            runCatching { dao.deleteModel(entity.id) }
            throw t
        }
    }

    suspend fun retryDownload(model: ModelEntity): Result<Unit> = runCatching {
        val url = model.sourceUrl ?: throw IllegalArgumentException("Missing source URL")
        _failedDownloads.update { it - model.id }
        enqueue(model.copy(downloadId = null), url)
    }

    suspend fun cancelDownload(model: ModelEntity) {
        model.downloadId?.let { downloads.cancel(it) }
        val file = modelFile(model)
        if (file.exists()) file.delete()
        dao.setDownloadId(model.id, null)
        dao.deleteModel(model.id)
        _downloadStates.update { it - model.id }
        _failedDownloads.update { it - model.id }
        if (settings.settings.first().activeModelId == model.id) {
            settings.setActiveModel(null)
        }
    }

    suspend fun importFromUri(uri: Uri, preferredName: String? = null): Result<Unit> {
        _importing.value = true
        return try {
            withContext(Dispatchers.IO) {
                val resolver = context.contentResolver
                val sourceName = queryDisplayName(uri) ?: "imported-model.gguf"
                var target: File? = null
                var success = false
                try {
                    val input = resolver.openInputStream(uri) ?: throw IOException("Cannot open file")
                    input.use { source ->
                        val header = ByteArray(8)
                        var headerRead = 0
                        while (headerRead < header.size) {
                            val read = source.read(header, headerRead, header.size - headerRead)
                            if (read <= 0) break
                            headerRead += read
                        }
                        if (headerRead < header.size) throw IOException("Invalid model")
                        val format = GgufMetadataReader.detectFormat(header)
                            ?: throw IOException("Invalid model")
                        val baseName = sourceName.substringBeforeLast('.', sourceName)
                            .ifBlank { "imported-model" }
                        val safe = ModelDownloadManager.sanitizeFileName(
                            "$baseName.${format.extension}",
                        )
                        val existingNames = (dao.modelsOnce().map { it.fileName } + listFiles()).toSet()
                        val fileName = ModelDownloadManager.uniqueFileName(safe) { it in existingNames }
                        val targetFile = downloads.fileFor(fileName)
                        targetFile.parentFile?.mkdirs()
                        target = targetFile
                        targetFile.outputStream().use { destination ->
                            destination.write(header)
                            source.copyTo(destination, DEFAULT_BUFFER_SIZE * 4)
                        }
                        if (!targetFile.exists() || targetFile.length() <= 0L) {
                            throw IOException("Empty file")
                        }
                        val info = if (format == ModelFormat.GGUF) {
                            try {
                                GgufMetadataReader.read(targetFile)
                            } catch (t: Throwable) {
                                throw IOException("Invalid model", t)
                            }
                        } else {
                            null
                        }
                        val displayName = preferredName?.trim()?.takeIf { it.isNotEmpty() }
                            ?: info?.name
                            ?: baseName
                        val entity = ModelEntity(
                            id = "custom-" + UUID.randomUUID(),
                            displayName = displayName,
                            fileName = fileName,
                            sizeBytes = targetFile.length(),
                            sourceUrl = null,
                            isCustom = true,
                            format = format.name,
                            architecture = info?.architecture,
                            chatFormat = info?.chatFormat?.name,
                            disableThinking = if (format == ModelFormat.GGUF) {
                                info?.architecture.orEmpty().startsWith("qwen3")
                            } else {
                                displayName.contains("qwen", ignoreCase = true) ||
                                    baseName.contains("qwen", ignoreCase = true)
                            },
                            minRamGb = estimateMinRam(targetFile.length()),
                            descriptionEn = null,
                            descriptionId = null,
                            license = null,
                            addedAt = System.currentTimeMillis(),
                            downloadId = null,
                        )
                        dao.upsertModel(entity)
                        success = true
                    }
                    Result.success(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Result.failure(t)
                } finally {
                    if (!success) {
                        target?.let { file -> runCatching { if (file.exists()) file.delete() } }
                    }
                }
            }
        } finally {
            _importing.value = false
        }
    }

    private fun estimateMinRam(sizeBytes: Long): Int = when {
        sizeBytes < 150L * 1024 * 1024 -> 2
        sizeBytes < 900L * 1024 * 1024 -> 4
        sizeBytes < 2_200_000_000L -> 6
        else -> 8
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun listFiles(): List<String> {
        return downloads.modelsDir.listFiles()?.map { it.name }.orEmpty()
    }

    suspend fun useModel(model: ModelEntity) {
        settings.setActiveModel(model.id)
    }

    suspend fun loadModel(model: ModelEntity): Result<Int> {
        val file = modelFile(model)
        if (!file.exists()) return Result.failure(FileNotFoundException(model.fileName))
        engine.stop()
        val desiredContext = settings.settings.first().contextSize
        val format = ModelFormat.fromStored(model.format)
        return engine.load(model.id, file.absolutePath, format, desiredContext)
    }

    suspend fun unloadModel() {
        engine.unload()
    }

    suspend fun ensureLoaded(model: ModelEntity): Result<Int> {
        val file = modelFile(model)
        if (!file.exists()) return Result.failure(FileNotFoundException(model.fileName))
        val desiredContext = settings.settings.first().contextSize
        val format = ModelFormat.fromStored(model.format)
        if (engine.isLoaded(model.id, format, desiredContext)) {
            return Result.success(engine.runtimeContextSize.value)
        }
        engine.stop()
        return engine.load(model.id, file.absolutePath, format, desiredContext)
    }

    suspend fun deleteModel(model: ModelEntity) {
        model.downloadId?.let { downloads.cancel(it) }
        if (engine.loadedModelId.value == model.id) {
            engine.unload()
        }
        val file = modelFile(model)
        if (file.exists()) file.delete()
        if (settings.settings.first().activeModelId == model.id) {
            settings.setActiveModel(null)
        }
        _downloadStates.update { it - model.id }
        _failedDownloads.update { it - model.id }
        dao.deleteModel(model.id)
    }

    suspend fun activeModelId(): String? = settings.settings.first().activeModelId

    companion object {
        const val MAX_PREFILL_TOKENS = 500
        const val MAX_OUTPUT_TOKENS = 1024
    }
}
