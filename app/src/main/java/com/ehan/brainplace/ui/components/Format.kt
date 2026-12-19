package com.ehan.brainplace.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ehan.brainplace.R
import java.util.Locale

private const val MB = 1024.0 * 1024.0
private const val GB = 1024.0 * MB

@Composable
fun fileSizeLabel(bytes: Long): String {
    if (bytes <= 0L) return stringResource(R.string.size_mb, "0")
    val mb = bytes / MB
    return if (mb < 1000.0) {
        val text = if (mb >= 100.0 || mb == mb.toLong().toDouble()) {
            String.format(Locale.US, "%.0f", mb)
        } else {
            String.format(Locale.US, "%.1f", mb)
        }
        stringResource(R.string.size_mb, text)
    } else {
        val gb = bytes / GB
        stringResource(R.string.size_gb, String.format(Locale.US, "%.2f", gb))
    }
}
