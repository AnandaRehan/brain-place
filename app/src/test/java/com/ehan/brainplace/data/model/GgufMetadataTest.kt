package com.ehan.brainplace.data.model

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GgufMetadataTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun writeGguf(
        fields: List<Pair<String, Any>>,
        version: Int = 3,
    ): File {
        val out = java.io.ByteArrayOutputStream()
        fun u32(value: Int) {
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array())
        }
        fun u64(value: Long) {
            out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array())
        }
        fun string(value: String) {
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            u64(bytes.size.toLong())
            out.write(bytes)
        }
        out.write("GGUF".toByteArray(StandardCharsets.US_ASCII))
        u32(version)
        u64(0)
        u64(fields.size.toLong())
        for ((key, value) in fields) {
            string(key)
            when (value) {
                is String -> {
                    u32(8)
                    string(value)
                }
                is Int -> {
                    u32(4)
                    u32(value)
                }
                is List<*> -> {
                    u32(9)
                    u32(8)
                    u64(value.size.toLong())
                    value.forEach { string(it as String) }
                }
            }
        }
        val file = temp.newFile("test.gguf")
        file.writeBytes(out.toByteArray())
        return file
    }

    @Test
    fun readsArchitectureNameAndTemplate() {
        val file = writeGguf(
            listOf(
                "general.architecture" to "qwen2",
                "general.name" to "Qwen2.5 0.5B",
                "tokenizer.chat_template" to "{{ '<|im_start|>' }}",
            ),
        )
        val info = GgufMetadataReader.read(file)
        assertEquals("qwen2", info.architecture)
        assertEquals("Qwen2.5 0.5B", info.name)
        assertEquals("{{ '<|im_start|>' }}", info.chatTemplate)
        assertEquals(GgufChatFormat.CHATML, info.chatFormat)
    }

    @Test
    fun skipsArrayValues() {
        val file = writeGguf(
            listOf(
                "tokenizer.tokens" to listOf("a", "b", "c"),
                "general.architecture" to "llama",
                "general.name" to "Llama",
            ),
        )
        val info = GgufMetadataReader.read(file)
        assertEquals("llama", info.architecture)
        assertNull(info.chatTemplate)
    }

    @Test(expected = java.io.IOException::class)
    fun rejectsNonGgufFile() {
        val file = temp.newFile("bad.gguf")
        file.writeText("not a model")
        GgufMetadataReader.read(file)
    }

    @Test
    fun detectsContainerFormatFromMagic() {
        val litert = "LITERTLM".toByteArray(Charsets.US_ASCII)
        assertEquals(ModelFormat.LITERTLM, GgufMetadataReader.detectFormat(litert))
        assertEquals(
            ModelFormat.GGUF,
            GgufMetadataReader.detectFormat("GGUF".toByteArray() + byteArrayOf(3, 0, 0, 0)),
        )
        assertEquals(
            ModelFormat.GGUF,
            GgufMetadataReader.detectFormat("GGUF".toByteArray() + byteArrayOf(1, 0, 0, 0)),
        )
        assertNull(
            GgufMetadataReader.detectFormat("GGUF".toByteArray() + byteArrayOf(9, 0, 0, 0)),
        )
        assertNull(GgufMetadataReader.detectFormat("not a model".toByteArray()))
        assertNull(GgufMetadataReader.detectFormat(ByteArray(4)))
    }

    @Test
    fun detectsContainerFormatFromFileAndExtension() {
        val litertFile = temp.newFile("model.litertlm").apply {
            writeBytes("LITERTLM".toByteArray() + ByteArray(16))
        }
        assertEquals(ModelFormat.LITERTLM, GgufMetadataReader.detectFormat(litertFile))
        val garbage = temp.newFile("garbage.gguf").apply { writeText("hello") }
        assertNull(GgufMetadataReader.detectFormat(garbage))
        assertEquals(ModelFormat.GGUF, ModelFormat.fromFileName("model.GGUF"))
        assertEquals(ModelFormat.LITERTLM, ModelFormat.fromFileName("model.litertlm"))
        assertNull(ModelFormat.fromFileName("model.bin"))
    }

    @Test
    fun detectsFormatsFromTemplateAndArchitecture() {
        assertEquals(
            GgufChatFormat.LLAMA3,
            GgufMetadataReader.detectChatFormat("llama", "<|start_header_id|>"),
        )
        assertEquals(
            GgufChatFormat.GEMMA,
            GgufMetadataReader.detectChatFormat("gemma", "<start_of_turn>"),
        )
        assertEquals(
            GgufChatFormat.LLAMA2,
            GgufMetadataReader.detectChatFormat("llama", "<<SYS>>"),
        )
        assertEquals(
            GgufChatFormat.PHI3,
            GgufMetadataReader.detectChatFormat("phi3", null),
        )
        assertEquals(
            GgufChatFormat.MISTRAL,
            GgufMetadataReader.detectChatFormat("mistral", null),
        )
        assertEquals(
            GgufChatFormat.CHATML,
            GgufMetadataReader.detectChatFormat("qwen2", null),
        )
    }
}
