package com.ehan.brainplace.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ehan.brainplace.BuildConfig
import com.ehan.brainplace.R
import com.ehan.brainplace.data.settings.AppLanguage
import com.ehan.brainplace.data.settings.ThemeMode
import com.ehan.brainplace.ui.components.ConfirmDialog
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onClearChats: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val defaultPrompt = stringResource(R.string.default_system_prompt)
    var promptText by remember { mutableStateOf(settings.systemPrompt.ifEmpty { defaultPrompt }) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(settings.systemPrompt, defaultPrompt) {
        val expected = settings.systemPrompt.ifEmpty { defaultPrompt }
        if (settings.systemPrompt.isEmpty() && promptText != expected) {
            promptText = expected
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.settings_title)) })
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "persona") {
                SettingsSection(stringResource(R.string.section_persona)) {
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { value ->
                            promptText = value
                            viewModel.setSystemPrompt(if (value == defaultPrompt) "" else value)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.system_prompt)) },
                        supportingText = { Text(stringResource(R.string.system_prompt_desc)) },
                        minLines = 3,
                        maxLines = 8,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = {
                                promptText = defaultPrompt
                                viewModel.setSystemPrompt("")
                            },
                            enabled = settings.systemPrompt.isNotEmpty(),
                        ) {
                            Text(stringResource(R.string.reset_default))
                        }
                    }
                }
            }

            item(key = "generation") {
                SettingsSection(stringResource(R.string.section_generation)) {
                    SettingSlider(
                        label = stringResource(R.string.temperature),
                        description = stringResource(R.string.temperature_desc),
                        value = settings.temperature,
                        valueRange = 0f..1.5f,
                        valueText = { String.format(Locale.US, "%.2f", it) },
                        onCommit = viewModel::setTemperature,
                    )
                    SettingSlider(
                        label = stringResource(R.string.top_p),
                        description = stringResource(R.string.top_p_desc),
                        value = settings.topP,
                        valueRange = 0.05f..1f,
                        valueText = { String.format(Locale.US, "%.2f", it) },
                        onCommit = viewModel::setTopP,
                    )
                    SettingSlider(
                        label = stringResource(R.string.max_tokens),
                        description = stringResource(R.string.max_tokens_desc),
                        value = settings.maxTokens.toFloat(),
                        valueRange = 64f..1024f,
                        steps = 14,
                        valueText = { stringResource(R.string.tokens_count, it.roundToInt()) },
                        onCommit = { viewModel.setMaxTokens((it / 64f).roundToInt() * 64) },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.context_size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceButton(
                            text = stringResource(R.string.context_2048),
                            selected = settings.contextSize < 4096,
                            onClick = { viewModel.setContextSize(2048) },
                        )
                        ChoiceButton(
                            text = stringResource(R.string.context_4096),
                            selected = settings.contextSize >= 4096,
                            onClick = { viewModel.setContextSize(4096) },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.context_size_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "appearance") {
                SettingsSection(stringResource(R.string.section_appearance)) {
                    Text(
                        text = stringResource(R.string.theme),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    ThemeMode.entries.forEach { mode ->
                        RadioRow(
                            label = when (mode) {
                                ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                                ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                                ThemeMode.DARK -> stringResource(R.string.theme_dark)
                            },
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.language),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    AppLanguage.entries.forEach { language ->
                        RadioRow(
                            label = when (language) {
                                AppLanguage.SYSTEM -> stringResource(R.string.language_system)
                                AppLanguage.INDONESIAN -> stringResource(R.string.language_id)
                                AppLanguage.ENGLISH -> stringResource(R.string.language_en)
                            },
                            selected = settings.language == language,
                            onClick = { viewModel.setLanguage(language) },
                        )
                    }
                }
            }

            item(key = "about") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenAbout),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.about_app),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.about_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.version_label, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "danger") {
                SettingsSection(stringResource(R.string.section_danger)) {
                    DangerRow(
                        title = stringResource(R.string.clear_chats),
                        description = stringResource(R.string.clear_chats_desc),
                        icon = Icons.Rounded.DeleteOutline,
                        onClick = { showClearConfirm = true },
                    )
                    Spacer(Modifier.height(4.dp))
                    DangerRow(
                        title = stringResource(R.string.reset_settings),
                        description = stringResource(R.string.reset_settings_desc),
                        icon = Icons.Rounded.Refresh,
                        onClick = { showResetConfirm = true },
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.clear_chats_title),
            text = stringResource(R.string.clear_chats_confirm),
            confirmLabel = stringResource(R.string.delete),
            destructive = true,
            onConfirm = onClearChats,
            onDismiss = { showClearConfirm = false },
        )
    }
    if (showResetConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.reset_title),
            text = stringResource(R.string.reset_confirm),
            confirmLabel = stringResource(R.string.reset_default),
            onConfirm = viewModel::resetDefaults,
            onDismiss = { showResetConfirm = false },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingSlider(
    label: String,
    description: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: @Composable (Float) -> String,
    onCommit: (Float) -> Unit,
    steps: Int = 0,
) {
    var localValue by remember(value) { mutableStateOf(value) }
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText(localValue),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = localValue,
            onValueChange = { localValue = it },
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = { onCommit(localValue) },
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ChoiceButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    if (selected) {
        Button(onClick = onClick) { Text(text) }
    } else {
        OutlinedButton(onClick = onClick) { Text(text) }
    }
}

@Composable
private fun RadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DangerRow(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
