package com.ehan.brainplace.ui.models

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ehan.brainplace.R
import com.ehan.brainplace.data.download.DownloadPhase
import com.ehan.brainplace.data.download.ModelDownloadManager
import com.ehan.brainplace.data.model.ModelFormat
import com.ehan.brainplace.ui.components.ConfirmDialog
import com.ehan.brainplace.ui.components.fileSizeLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(viewModel: ModelsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ModelItem?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importFromUri(uri)
    }

    LaunchedEffect(resources) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(
                resources.getString(message.resId, *message.args.toTypedArray()),
            )
        }
    }

    val isIndonesian = LocalConfiguration.current.locales[0].language in setOf("in", "id")

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.models_title)) },
                actions = {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_model))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 8.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "active") {
                ActiveModelCard(
                    active = state.active,
                    loadedContextSize = state.loadedContextSize,
                    onLoad = viewModel::loadModel,
                    onUnload = viewModel::unloadModel,
                )
            }
            if (state.importing) {
                item(key = "importing") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.import_progress),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            item(key = "mine_header") {
                SectionHeader(stringResource(R.string.my_models_section))
            }
            if (state.mine.isEmpty()) {
                item(key = "mine_empty") {
                    Text(
                        text = stringResource(R.string.no_models_my),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            } else {
                items(state.mine, key = { "mine-${it.id}" }) { item ->
                    ModelCard(
                        item = item,
                        isIndonesian = isIndonesian,
                        onDownload = { item.catalog?.let(viewModel::downloadCatalog) },
                        onCancel = { viewModel.cancelDownload(item.id) },
                        onRetry = { viewModel.retryDownload(item.id) },
                        onUse = { viewModel.useModel(item.id) },
                        onDelete = { pendingDelete = item },
                    )
                }
            }

            item(key = "recommended_header") {
                Column {
                    SectionHeader(stringResource(R.string.recommended_section))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.recommended_caption),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            items(state.recommended, key = { "rec-${it.id}" }) { item ->
                ModelCard(
                    item = item,
                    isIndonesian = isIndonesian,
                    onDownload = { item.catalog?.let(viewModel::downloadCatalog) },
                    onCancel = { viewModel.cancelDownload(item.id) },
                    onRetry = { viewModel.retryDownload(item.id) },
                    onUse = { viewModel.useModel(item.id) },
                    onDelete = { pendingDelete = item },
                )
            }
        }
    }

    if (showAddDialog) {
        AddModelDialog(
            onDismiss = { showAddDialog = false },
            onAddUrl = viewModel::addFromUrl,
            onPickFile = { picker.launch(arrayOf("*/*")) },
        )
    }

    pendingDelete?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.delete_model_title, item.displayName),
            text = stringResource(R.string.delete_model_desc),
            confirmLabel = stringResource(R.string.delete_model),
            destructive = true,
            onConfirm = { viewModel.deleteModel(item.id) },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun ActiveModelCard(
    active: ModelItem?,
    loadedContextSize: Int,
    onLoad: (String) -> Unit,
    onUnload: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Memory,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.active_model_title),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = active?.displayName ?: stringResource(R.string.no_active_model),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (active?.loading == true) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (active == null) {
                Text(
                    text = stringResource(R.string.no_active_model_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                val status = when {
                    active.loading -> stringResource(R.string.model_loading)
                    active.loaded -> stringResource(R.string.active_loaded)
                    !active.exists -> stringResource(R.string.file_missing_error)
                    else -> stringResource(R.string.active_not_loaded)
                }
                Text(text = status, style = MaterialTheme.typography.bodyMedium)
                if (active.loaded) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.tokens_count, loadedContextSize),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (active.loaded || active.exists) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        if (active.loaded) {
                            OutlinedButton(onClick = onUnload) {
                                Text(stringResource(R.string.unload_model))
                            }
                        } else {
                            Button(
                                onClick = { onLoad(active.id) },
                                enabled = !active.loading,
                            ) {
                                Text(stringResource(R.string.load_model))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelCard(
    item: ModelItem,
    isIndonesian: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onUse: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (item.isCustom) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.custom_tag),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    val description = when {
                        isIndonesian -> item.descriptionId ?: item.descriptionEn
                        else -> item.descriptionEn ?: item.descriptionId
                    }
                    if (!description.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (item.loading) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                InfoChip(
                    when (item.format) {
                        ModelFormat.GGUF -> stringResource(R.string.format_gguf)
                        ModelFormat.LITERTLM -> stringResource(R.string.format_litertlm)
                    },
                )
                InfoChip(fileSizeLabel(item.sizeBytes))
                InfoChip(stringResource(R.string.requires_ram, item.minRamGb))
                if (item.exists) {
                    InfoChip(stringResource(R.string.downloaded))
                }
            }
            Spacer(Modifier.height(10.dp))
            val downloadState = item.downloadState
            when {
                item.downloading && downloadState != null -> {
                    DownloadProgress(
                        item = item,
                        state = downloadState,
                        onCancel = onCancel,
                    )
                }
                item.failed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.download_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onRetry) {
                            Text(stringResource(R.string.retry))
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.delete_model),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item.exists -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.delete_model),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (item.active) {
                            FilledTonalButton(onClick = {}, enabled = false) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.in_use))
                            }
                        } else {
                            Button(onClick = onUse) {
                                Text(stringResource(R.string.use_model))
                            }
                        }
                    }
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.isCustom) {
                            IconButton(onClick = onDelete) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.delete_model),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        val hasSourceUrl = item.entity?.sourceUrl?.isNotBlank() == true
                        when {
                            item.catalog != null || hasSourceUrl -> {
                                FilledTonalButton(onClick = if (item.catalog != null) onDownload else onRetry) {
                                    Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.download))
                                }
                            }
                            item.exists -> Unit
                            else -> {
                                Text(
                                    text = stringResource(R.string.file_missing_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadProgress(
    item: ModelItem,
    state: com.ehan.brainplace.data.download.DownloadState,
    onCancel: () -> Unit,
) {
    val total = if (state.totalBytes > 0) state.totalBytes else item.sizeBytes
    val downloaded = state.downloadedBytes.coerceAtLeast(0L)
    val indeterminate = total <= 0L || (downloaded == 0L && state.phase == DownloadPhase.PENDING)
    if (indeterminate) {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
        )
    } else {
        val fraction = (downloaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
        )
    }
    Spacer(Modifier.height(6.dp))
    val downloadedLabel = fileSizeLabel(downloaded)
    val progressText = if (total > 0) {
        stringResource(R.string.download_progress_size, downloadedLabel, fileSizeLabel(total))
    } else {
        stringResource(R.string.download_progress_unknown, downloadedLabel)
    }
    val statusLabel = if (state.phase == DownloadPhase.PAUSED) {
        stringResource(R.string.download_paused)
    } else {
        stringResource(R.string.downloading)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$statusLabel · $progressText",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.cancel_download))
        }
    }
}

@Composable
private fun InfoChip(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AddModelDialog(
    onDismiss: () -> Unit,
    onAddUrl: (String, String) -> Unit,
    onPickFile: () -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_model_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.from_url),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        urlError = false
                    },
                    label = { Text(stringResource(R.string.url_label)) },
                    placeholder = { Text(stringResource(R.string.url_hint)) },
                    singleLine = true,
                    isError = urlError,
                    supportingText = if (urlError) {
                        {
                            Text(stringResource(R.string.invalid_url))
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name_label)) },
                    placeholder = { Text(stringResource(R.string.name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val trimmed = url.trim()
                        if (trimmed.startsWith("https://") &&
                            ModelDownloadManager.fileNameFromUrl(trimmed) != null
                        ) {
                            onAddUrl(trimmed, name)
                            onDismiss()
                        } else {
                            urlError = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.download_start))
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                OutlinedButton(
                    onClick = {
                        onPickFile()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.import_file))
                }
                Text(
                    text = stringResource(R.string.import_file_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.from_url_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        },
    )
}
