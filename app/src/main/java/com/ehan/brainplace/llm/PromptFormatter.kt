package com.ehan.brainplace.llm

import com.ehan.brainplace.data.model.GgufChatFormat

data class PromptTurn(val role: String, val content: String)

/**
 * Builds the raw prompt expected by a GGUF model. llama.cpp does not apply a chat
 * template itself, so the app uses the same markers the model was trained on.
 */
object PromptFormatter {
    fun format(
        format: GgufChatFormat,
        systemPrompt: String,
        history: List<PromptTurn>,
        prompt: String,
        disableThinking: Boolean = false,
    ): String {
        val messages = buildList {
            val system = systemPrompt.trim()
            if (format != GgufChatFormat.GEMMA &&
                format != GgufChatFormat.LLAMA2 &&
                format != GgufChatFormat.MISTRAL &&
                system.isNotEmpty()
            ) {
                add(Message("system", system))
            }
            // A conversation always starts with a user turn.
            history.dropWhile { it.role != "user" }.forEach { turn ->
                if (turn.content.isNotBlank()) {
                    add(Message(if (turn.role == "user") "user" else "assistant", turn.content))
                }
            }
            add(Message("user", prompt))
        }
        return when (format) {
            GgufChatFormat.CHATML -> chatMl(messages, disableThinking)
            GgufChatFormat.LLAMA3 -> llama3(messages)
            GgufChatFormat.GEMMA -> gemma(messages, systemPrompt)
            GgufChatFormat.LLAMA2 -> llama2(messages, systemPrompt)
            GgufChatFormat.MISTRAL -> mistral(messages, systemPrompt)
            GgufChatFormat.PHI3 -> phi3(messages)
        }
    }

    fun stopSequences(format: GgufChatFormat): List<String> = when (format) {
        GgufChatFormat.CHATML -> listOf("<|im_end|>")
        GgufChatFormat.LLAMA3 -> listOf("<|eot_id|>", "<|end_of_text|>")
        GgufChatFormat.GEMMA -> listOf("<end_of_turn>", "<eos>")
        GgufChatFormat.LLAMA2 -> listOf("</s>", "[INST]")
        GgufChatFormat.MISTRAL -> listOf("</s>", "[INST]")
        GgufChatFormat.PHI3 -> listOf("<|end|>", "<|user|>")
    }

    /** Removes leftover stop markers a backend may include in the last chunk. */
    fun clean(text: String, format: GgufChatFormat): String {
        var result = text.trim()
        val markers = stopSequences(format) +
            listOf("<|im_end|>", "<|eot_id|>", "<end_of_turn>", "<|end|>")
        for (marker in markers) {
            while (result.endsWith(marker)) {
                result = result.removeSuffix(marker).trimEnd()
            }
        }
        return result
    }

    private fun chatMl(messages: List<Message>, disableThinking: Boolean): String = buildString {
        for (message in messages) {
            append("<|im_start|>").append(message.role).append('\n')
            append(message.content).append("<|im_end|>\n")
        }
        append("<|im_start|>assistant\n")
        if (disableThinking) {
            append(" thinking\n\n</think>\n\n")
        }
    }

    private fun llama3(messages: List<Message>): String = buildString {
        // llama.cpp adds the BOS token itself when tokenizing.
        for (message in messages) {
            append("<|start_header_id|>").append(message.role).append("<|end_header_id|>\n\n")
            append(message.content).append("<|eot_id|>")
        }
        append("<|start_header_id|>assistant<|end_header_id|>\n\n")
    }

    private fun gemma(messages: List<Message>, systemPrompt: String): String = buildString {
        val system = systemPrompt.trim()
        var systemPending = system.isNotEmpty()
        for (message in messages) {
            val role = if (message.role == "assistant") "model" else "user"
            var content = message.content
            if (role == "user" && systemPending) {
                content = "$system\n\n$content"
                systemPending = false
            }
            append("<start_of_turn>").append(role).append('\n')
            append(content).append("<end_of_turn>\n")
        }
        append("<start_of_turn>model\n")
    }

    private fun llama2(messages: List<Message>, systemPrompt: String): String = buildString {
        val system = systemPrompt.trim()
        var systemPending = system.isNotEmpty()
        var firstUser = true
        for (message in messages) {
            if (message.role == "assistant") {
                append(' ').append(message.content).append(" </s>")
            } else {
                append(if (firstUser) "[INST] " else "<s>[INST] ")
                firstUser = false
                if (systemPending) {
                    append("<<SYS>>\n").append(system).append("\n<</SYS>>\n\n")
                    systemPending = false
                }
                append(message.content).append(" [/INST]")
            }
        }
    }

    private fun mistral(messages: List<Message>, systemPrompt: String): String = buildString {
        val system = systemPrompt.trim()
        var systemPending = system.isNotEmpty()
        var firstUser = true
        for (message in messages) {
            if (message.role == "assistant") {
                append(' ').append(message.content).append("</s>")
            } else {
                append(if (firstUser) "[INST] " else "<s>[INST] ")
                firstUser = false
                if (systemPending) {
                    append(system).append("\n\n")
                    systemPending = false
                }
                append(message.content).append(" [/INST]")
            }
        }
    }

    private fun phi3(messages: List<Message>): String = buildString {
        for (message in messages) {
            append("<|").append(message.role).append("|>\n")
            append(message.content).append("<|end|>\n")
        }
        append("<|assistant|>\n")
    }

    private data class Message(val role: String, val content: String)
}

/**
 * Drops ` thinking...</think>` blocks from a token stream, including when a tag is split
 * across chunks. Other text passes through immediately, except for a short trailing
 * buffer that might be the beginning of a tag.
 */
class ThinkingStripper {
    private val pending = StringBuilder()
    private var insideThinking = false

    fun feed(chunk: String): String {
        pending.append(chunk)
        val out = StringBuilder()
        while (true) {
            if (insideThinking) {
                val end = pending.indexOf(CLOSE_TAG)
                if (end < 0) {
                    keepTail(CLOSE_TAG.length - 1)
                    break
                }
                pending.delete(0, end + CLOSE_TAG.length)
                insideThinking = false
            } else {
                val start = pending.indexOf(OPEN_TAG)
                if (start < 0) {
                    val keep = OPEN_TAG.length - 1
                    if (pending.length > keep) {
                        out.append(pending, 0, pending.length - keep)
                        pending.delete(0, pending.length - keep)
                    }
                    break
                }
                out.append(pending, 0, start)
                pending.delete(0, start + OPEN_TAG.length)
                insideThinking = true
            }
        }
        return out.toString()
    }

    fun finish(): String {
        val tail = if (insideThinking) "" else pending.toString()
        pending.clear()
        insideThinking = false
        return tail
    }

    private fun keepTail(count: Int) {
        if (pending.length > count) {
            pending.delete(0, pending.length - count)
        }
    }

    private companion object {
        const val OPEN_TAG = "<think>"
        const val CLOSE_TAG = "</think>"
    }
}
