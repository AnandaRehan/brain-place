package com.ehan.brainplace.ui.models

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ehan.brainplace.BrainPlaceApp
import com.ehan.brainplace.R
import com.ehan.brainplace.data.db.ModelEntity
import com.ehan.brainplace.data.download.DownloadPhase
import com.ehan.brainplace.data.download.DownloadState
import com.ehan.brainplace.data.model.CatalogModel
import com.ehan.brainplace.data.model.ModelCatalog
import com.ehan.brainplace.data.model.ModelFormat
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UiMessage(@param:StringRes val resId: Int, val args: List<Any> = emptyList())

data class ModelItem(
    val id: String,
    val displayName: String,
    val fileName: String,
    val format: ModelFormat,
    val sizeBytes: Long,
    val minRamGb: Int,
    val descriptionEn: String?,
    val descriptionId: String?,
    val isCustom: Boolean,
    val exists: Boolean,
    val downloadState: DownloadState?,
    val failed: Boolean,
    val active: Boolean,
    val loaded: Boolean,
    val loading: Boolean,
    val catalog: CatalogModel? = null,
    val entity: ModelEntity? = null,
) {
    val downloading: Boolean
        get() = downloadState != null &&
            downloadState.phase != DownloadPhase.FAILED &&
            downloadState.phase != DownloadPhase.SUCCESSFUL
}

data class ModelsUiState(
    val active: ModelItem? = null,
    val mine: List<ModelItem> = emptyList(),
    val recommended: List<ModelItem> = emptyList(),
    val importing: Boolean = false,
    val loadedContextSize: Int = 0,
    val maxContextSize: Int = 2048,
)

private data class BaseState(
    val models: List<ModelEntity>,
    val states: Map<String, DownloadState>,
    val failed: Set<String>,
    val importing: Boolean,
)

private data class RuntimeState(
    val activeModel: ModelEntity?,
    val loadedModelId: String?,
    val loadingModelId: String?,
    val loadedContextSize: Int,
    val maxContextSize: Int,
)

class ModelsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BrainPlaceApp
    private val container = app.container
    private val manager = container.modelManager
    private val engine = container.engine

    private val messageChannel = Channel<UiMessage>(Channel.BUFFERED)
    val messages: Flow<UiMessage> = messageChannel.receiveAsFlow()

    private val baseState = combine(
        manager.models,
        manager.downloadStates,
        manager.failedDownloads,
        manager.importing,
    ) { models, states, failed, importing ->
        BaseState(models, states, failed, importing)
    }

    private val runtimeState = combine(
        manager.activeModel,
        engine.loadedModelId,
        engine.loadingModelId,
        engine.loadedContextSize,
        manager.settingsFlow,
    ) { active, loaded, loading, loadedContext, settings ->
        RuntimeState(active, loaded, loading, loadedContext, settings.contextSize)
    }

    val uiState: StateFlow<ModelsUiState> = combine(baseState, runtimeState) { base, runtime ->
        buildState(base, runtime)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ModelsUiState())

    private fun buildState(base: BaseState, runtime: RuntimeState): ModelsUiState {
        val catalogById = ModelCatalog.models.associateBy { it.id }
        fun exists(model: ModelEntity): Boolean =
            model.downloadId == null && manager.modelFile(model).exists()

        fun fromEntity(entity: ModelEntity): ModelItem {
            val catalog = catalogById[entity.id]
            val fileExists = exists(entity)
            return ModelItem(
                id = entity.id,
                displayName = entity.displayName,
                fileName = entity.fileName,
                format = ModelFormat.fromStored(entity.format),
                sizeBytes = if (entity.sizeBytes > 0) entity.sizeBytes else catalog?.sizeBytes ?: 0,
                minRamGb = entity.minRamGb,
                descriptionEn = entity.descriptionEn ?: catalog?.descriptionEn,
                descriptionId = entity.descriptionId ?: catalog?.descriptionId,
                isCustom = entity.isCustom,
                exists = fileExists,
                downloadState = base.states[entity.id],
                failed = entity.id in base.failed,
                active = runtime.activeModel?.id == entity.id,
                loaded = runtime.loadedModelId == entity.id,
                loading = runtime.loadingModelId == entity.id,
                catalog = catalog,
                entity = entity,
            )
        }

        fun fromCatalog(catalog: CatalogModel, entity: ModelEntity?): ModelItem {
            val item = entity?.let(::fromEntity)
            if (item != null) return item
            return ModelItem(
                id = catalog.id,
                displayName = catalog.displayName,
                fileName = catalog.fileName,
                format = catalog.format,
                sizeBytes = catalog.sizeBytes,
                minRamGb = catalog.minRamGb,
                descriptionEn = catalog.descriptionEn,
                descriptionId = catalog.descriptionId,
                isCustom = false,
                exists = false,
                downloadState = base.states[catalog.id],
                failed = catalog.id in base.failed,
                active = runtime.activeModel?.id == catalog.id,
                loaded = runtime.loadedModelId == catalog.id,
                loading = runtime.loadingModelId == catalog.id,
                catalog = catalog,
                entity = null,
            )
        }

        val entitiesById = base.models.associateBy { it.id }
        val mine = base.models
            .filter { it.isCustom || exists(it) }
            .map(::fromEntity)
        val recommended = ModelCatalog.models
            .filter { catalog ->
                val entity = entitiesById[catalog.id]
                entity == null || !exists(entity)
            }
            .map { catalog -> fromCatalog(catalog, entitiesById[catalog.id]) }
        val active = runtime.activeModel?.let(::fromEntity)
        return ModelsUiState(
            active = active,
            mine = mine,
            recommended = recommended,
            importing = base.importing,
            loadedContextSize = runtime.loadedContextSize,
            maxContextSize = runtime.maxContextSize,
        )
    }

    fun downloadCatalog(catalog: CatalogModel) {
        viewModelScope.launch {
            manager.startCatalogDownload(catalog).onFailure {
                messageChannel.send(UiMessage(R.string.download_start_error))
            }
        }
    }

    fun cancelDownload(id: String) {
        val model = manager.models.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch { manager.cancelDownload(model) }
    }

    fun retryDownload(id: String) {
        val model = manager.models.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            manager.retryDownload(model).onFailure {
                messageChannel.send(UiMessage(R.string.download_start_error))
            }
        }
    }

    fun deleteModel(id: String) {
        val model = manager.models.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch { manager.deleteModel(model) }
    }

    fun useModel(id: String) {
        val model = manager.models.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch { manager.useModel(model) }
    }

    fun loadModel(id: String) {
        val model = manager.models.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            manager.loadModel(model).onFailure { error ->
                messageChannel.send(
                    UiMessage(
                        if (error is FileNotFoundException) R.string.file_missing_error
                        else R.string.model_load_error,
                    ),
                )
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch { manager.unloadModel() }
    }

    fun addFromUrl(url: String, name: String) {
        viewModelScope.launch {
            manager.addFromUrl(url, name).onFailure { error ->
                messageChannel.send(
                    UiMessage(
                        if (error is IllegalArgumentException) R.string.invalid_url
                        else R.string.download_start_error,
                    ),
                )
            }
        }
    }

    fun importFromUri(uri: Uri) {
        viewModelScope.launch {
            manager.importFromUri(uri).onFailure { error ->
                val res = if (error is IOException && error.message == "Invalid model") {
                    R.string.invalid_model
                } else {
                    R.string.import_failed
                }
                messageChannel.send(UiMessage(res))
            }
        }
    }
}
