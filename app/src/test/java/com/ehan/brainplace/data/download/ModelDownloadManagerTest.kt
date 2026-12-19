package com.ehan.brainplace.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelDownloadManagerTest {
    @Test
    fun sanitizeFileNameStripsUnsafeCharacters() {
        assertEquals("my_model_.gguf", ModelDownloadManager.sanitizeFileName("my model?.gguf"))
        assertEquals("c.gguf", ModelDownloadManager.sanitizeFileName("a/b\\c.gguf"))
        assertEquals(
            "my_model_.litertlm",
            ModelDownloadManager.sanitizeFileName("my model?.litertlm"),
        )
    }

    @Test
    fun sanitizeAddsGgufExtension() {
        assertEquals("tiny.gguf", ModelDownloadManager.sanitizeFileName("tiny"))
    }

    @Test
    fun uniqueFileNameAddsCounter() {
        val used = mutableSetOf("model.gguf")
        assertEquals("model_1.gguf", ModelDownloadManager.uniqueFileName("model.gguf") { it in used })
        used += "model_1.gguf"
        assertEquals("model_2.gguf", ModelDownloadManager.uniqueFileName("model.gguf") { it in used })
    }

    @Test
    fun uniqueFileNamePreservesLitertlmExtension() {
        val used = mutableSetOf("qwen.litertlm")
        assertEquals(
            "qwen_1.litertlm",
            ModelDownloadManager.uniqueFileName("qwen.litertlm") { it in used },
        )
    }

    @Test
    fun fileNameFromUrlSupportsBothFormats() {
        assertEquals(
            "model.litertlm",
            ModelDownloadManager.fileNameFromUrl(
                "https://huggingface.co/org/repo/resolve/main/model.litertlm?download=true",
            ),
        )
        assertEquals(
            "model.gguf",
            ModelDownloadManager.fileNameFromUrl("https://example.com/model.gguf"),
        )
        assertNull(ModelDownloadManager.fileNameFromUrl("https://example.com/model.bin"))
    }

    @Test
    fun normalizeHuggingFaceBlobLink() {
        assertEquals(
            "https://huggingface.co/org/repo/resolve/main/model.gguf",
            ModelDownloadManager.normalizeHuggingFaceUrl(
                "https://huggingface.co/org/repo/blob/main/model.gguf",
            ),
        )
        assertEquals(
            "https://example.com/model.gguf",
            ModelDownloadManager.normalizeHuggingFaceUrl("https://example.com/model.gguf"),
        )
    }
}
