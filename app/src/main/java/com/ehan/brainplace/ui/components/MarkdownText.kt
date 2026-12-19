package com.ehan.brainplace.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface MdBlock {
    data class TextBlock(val text: String) : MdBlock
    data class CodeBlock(val code: String, val language: String?) : MdBlock
}

/** Small Markdown subset: fenced code, headings, bullets, bold, and inline code. */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val blocks = remember(text) { parseBlocks(text) }
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    val inlineCodeColor = MaterialTheme.colorScheme.primary
    val linkColor = MaterialTheme.colorScheme.primary
    Column(modifier = modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) Spacer(Modifier.height(6.dp))
            when (block) {
                is MdBlock.CodeBlock -> {
                    Surface(
                        color = codeBackground,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = block.code,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = color,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                }
                is MdBlock.TextBlock -> {
                    Text(
                        text = inlineMarkdown(block.text, linkColor, codeBackground, inlineCodeColor),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                        lineHeight = 21.sp,
                    )
                }
            }
        }
    }
}

private fun parseBlocks(raw: String): List<MdBlock> {
    val text = raw.trim()
    if (text.isEmpty()) return emptyList()
    val parts = text.split("```")
    if (parts.size == 1) return listOf(MdBlock.TextBlock(formatPlainText(text)))
    val blocks = mutableListOf<MdBlock>()
    parts.forEachIndexed { index, part ->
        if (index % 2 == 0) {
            val chunk = part.trim()
            if (chunk.isNotEmpty()) blocks += MdBlock.TextBlock(formatPlainText(chunk))
        } else {
            val newline = part.indexOf('\n')
            val language = if (newline >= 0) {
                part.substring(0, newline).trim().takeIf { it.isNotEmpty() && it.length < 24 }
            } else {
                null
            }
            val code = if (newline >= 0) part.substring(newline + 1) else part
            blocks += MdBlock.CodeBlock(code.trimEnd(), language)
        }
    }
    return blocks
}

private fun formatPlainText(text: String): String = text.lines().joinToString("\n") { line ->
    val trimmed = line.trimEnd()
    val leading = trimmed.takeWhile { it == ' ' || it == '\t' }
    val content = trimmed.removePrefix(leading)
    when {
        content.startsWith("### ") -> "$leading**${content.removePrefix("### ")}**"
        content.startsWith("## ") -> "$leading**${content.removePrefix("## ")}**"
        content.startsWith("# ") -> "$leading**${content.removePrefix("# ")}**"
        content.startsWith("- ") -> "$leading• ${content.removePrefix("- ")}"
        content.startsWith("* ") -> "$leading• ${content.removePrefix("* ")}"
        else -> trimmed
    }
}

private fun inlineMarkdown(
    text: String,
    linkColor: Color,
    codeBackground: Color,
    codeColor: Color,
): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < text.length) {
        when {
            text.startsWith("**", index) -> {
                val end = text.indexOf("**", index + 2)
                if (end > index + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(text.substring(index + 2, end))
                    }
                    index = end + 2
                } else {
                    append("**")
                    index += 2
                }
            }
            text[index] == '`' -> {
                val end = text.indexOf('`', index + 1)
                if (end > index + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBackground,
                            color = codeColor,
                        ),
                    ) {
                        append(text.substring(index + 1, end))
                    }
                    index = end + 1
                } else {
                    append('`')
                    index++
                }
            }
            text.startsWith("http://", index) || text.startsWith("https://", index) -> {
                val end = text.indexOfFirstFrom(index) { it.isWhitespace() }.let {
                    if (it < 0) text.length else it
                }
                withStyle(SpanStyle(color = linkColor)) {
                    append(text.substring(index, end))
                }
                index = end
            }
            else -> {
                append(text[index])
                index++
            }
        }
    }
}

private fun String.indexOfFirstFrom(start: Int, predicate: (Char) -> Boolean): Int {
    for (i in start until length) {
        if (predicate(this[i])) return i
    }
    return -1
}
