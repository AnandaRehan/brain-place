package com.ehan.brainplace.llm

import com.ehan.brainplace.data.model.GgufChatFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptFormatterTest {
    @Test
    fun chatMlIncludesSystemHistoryAndAssistantHeader() {
        val prompt = PromptFormatter.format(
            format = GgufChatFormat.CHATML,
            systemPrompt = "Be brief.",
            history = listOf(
                PromptTurn("user", "Hi"),
                PromptTurn("assistant", "Hello"),
            ),
            prompt = "How are you?",
        )
        assertEquals(
            "<|im_start|>system\nBe brief.<|im_end|>\n" +
                "<|im_start|>user\nHi<|im_end|>\n" +
                "<|im_start|>assistant\nHello<|im_end|>\n" +
                "<|im_start|>user\nHow are you?<|im_end|>\n" +
                "<|im_start|>assistant\n",
            prompt,
        )
    }

    @Test
    fun chatMlCanDisableThinking() {
        val prompt = PromptFormatter.format(
            format = GgufChatFormat.CHATML,
            systemPrompt = "",
            history = emptyList(),
            prompt = "Hello",
            disableThinking = true,
        )
        assertTrue(prompt.endsWith("<|im_start|>assistant\n thinking\n\n</think>\n\n"))
    }

    @Test
    fun historyStartingWithAssistantIsDropped() {
        val prompt = PromptFormatter.format(
            format = GgufChatFormat.LLAMA3,
            systemPrompt = "System",
            history = listOf(
                PromptTurn("assistant", "Orphan"),
                PromptTurn("user", "Q1"),
                PromptTurn("assistant", "A1"),
            ),
            prompt = "Q2",
        )
        assertFalse(prompt.contains("Orphan"))
        assertTrue(prompt.contains("<|start_header_id|>system<|end_header_id|>\n\nSystem<|eot_id|>"))
        assertTrue(prompt.contains("<|start_header_id|>assistant<|end_header_id|>\n\nA1<|eot_id|>"))
        assertTrue(prompt.endsWith("<|start_header_id|>assistant<|end_header_id|>\n\n"))
    }

    @Test
    fun gemmaEmbedsSystemInFirstUserTurn() {
        val prompt = PromptFormatter.format(
            format = GgufChatFormat.GEMMA,
            systemPrompt = "S",
            history = emptyList(),
            prompt = "Hello",
        )
        assertEquals(
            "<start_of_turn>user\nS\n\nHello<end_of_turn>\n<start_of_turn>model\n",
            prompt,
        )
    }

    @Test
    fun phi3UsesRoleMarkers() {
        val prompt = PromptFormatter.format(
            format = GgufChatFormat.PHI3,
            systemPrompt = "",
            history = emptyList(),
            prompt = "Hi",
        )
        assertEquals("<|user|>\nHi<|end|>\n<|assistant|>\n", prompt)
    }

    @Test
    fun cleanStripsTrailingStopMarkers() {
        assertEquals(
            "Hello",
            PromptFormatter.clean("Hello<|im_end|>\n", GgufChatFormat.CHATML),
        )
        assertEquals(
            "Hello",
            PromptFormatter.clean("Hello</s>", GgufChatFormat.MISTRAL),
        )
    }

    @Test
    fun thinkingStripperHandlesSplitTags() {
        val stripper = ThinkingStripper()
        val out = StringBuilder()
        out.append(stripper.feed("<thi"))
        out.append(stripper.feed("nk>secret"))
        out.append(stripper.feed(" thoughts</thi"))
        out.append(stripper.feed("nk>Answer"))
        out.append(stripper.finish())
        assertEquals("Answer", out.toString())
    }

    @Test
    fun thinkingStripperLeavesPlainTextIntact() {
        val stripper = ThinkingStripper()
        val out = StringBuilder()
        out.append(stripper.feed("Hello <b>world"))
        out.append(stripper.feed("!"))
        out.append(stripper.finish())
        assertEquals("Hello <b>world!", out.toString())
    }
}
