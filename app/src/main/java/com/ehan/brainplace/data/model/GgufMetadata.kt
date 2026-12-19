package com.ehan.brainplace.data.model

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException

data class GgufInfo(
    val architecture: String?,
    val name: String?,
    val chatTemplate: String?,
    val chatFormat: GgufChatFormat,
)

/**
 * Reads just enough GGUF metadata to label an imported model and choose a prompt format.
 * GGUF is little-endian and metadata sits before the tensors; arrays are skipped
 * instead of loaded, since tokenizer tables can be large.
 */
object GgufMetadataReader {
    private const val MAGIC = "GGUF"
    private const val LITERTLM_MAGIC = "LITERTLM"
    private const val TYPE_STRING = 8
    private const val TYPE_ARRAY = 9
    private const val MAX_STRING_BYTES = 32L * 1024 * 1024
    private const val MAX_ARRAY_ITEMS = 50_000_000L
    private const val MAX_METADATA_ITEMS = 1_000_000L

    /** Returns the container format when [header] starts with a supported magic. */
    fun detectFormat(header: ByteArray): ModelFormat? {
        if (header.size >= 8 && String(header, 0, 8, Charsets.US_ASCII) == LITERTLM_MAGIC) {
            return ModelFormat.LITERTLM
        }
        if (header.size >= 8 && String(header, 0, 4, Charsets.US_ASCII) == MAGIC) {
            val version = readUInt32(header, 4)
            if (version in 1L..3L) return ModelFormat.GGUF
        }
        return null
    }

    /** Reads the first 8 bytes of [file] and detects its model format. */
    fun detectFormat(file: File): ModelFormat? = try {
        FileInputStream(file).use { input ->
            val header = ByteArray(8)
            var read = 0
            while (read < header.size) {
                val count = input.read(header, read, header.size - read)
                if (count <= 0) break
                read += count
            }
            if (read == header.size) detectFormat(header) else null
        }
    } catch (_: IOException) {
        null
    }

    fun read(file: File): GgufInfo = DataInputStream(
        BufferedInputStream(FileInputStream(file), 64 * 1024),
    ).use { input ->
        val magic = ByteArray(4)
        input.readFully(magic)
        if (String(magic, Charsets.US_ASCII) != MAGIC) {
            throw IOException("Not a GGUF file")
        }
        val version = input.readUInt32()
        if (version !in 1L..3L) {
            throw IOException("Unsupported GGUF version $version")
        }
        input.readUInt64() // tensor count
        val metadataCount = input.readUInt64()
        if (metadataCount < 0 || metadataCount > MAX_METADATA_ITEMS) {
            throw IOException("Invalid GGUF metadata")
        }

        var architecture: String? = null
        var name: String? = null
        var chatTemplate: String? = null

        var remaining = metadataCount
        while (remaining > 0) {
            val key = input.readString(MAX_STRING_BYTES)
            val type = input.readUInt32().toInt()
            when {
                key == "general.architecture" -> {
                    architecture = input.readStringValueOrSkip(type) ?: architecture
                }
                key == "general.name" || key == "general.basename" -> {
                    name = input.readStringValueOrSkip(type) ?: name
                }
                key == "tokenizer.chat_template" -> {
                    chatTemplate = input.readStringValueOrSkip(type) ?: chatTemplate
                }
                else -> input.skipValue(type)
            }
            remaining--
            if (architecture != null && name != null && chatTemplate != null) break
        }

        GgufInfo(
            architecture = architecture?.trim()?.lowercase()?.takeIf { it.isNotBlank() },
            name = name?.trim()?.takeIf { it.isNotBlank() },
            chatTemplate = chatTemplate,
            chatFormat = detectChatFormat(architecture, chatTemplate),
        )
    }

    fun detectChatFormat(architecture: String?, chatTemplate: String?): GgufChatFormat {
        val template = chatTemplate.orEmpty()
        val arch = architecture.orEmpty().lowercase()
        return when {
            template.contains("<|im_start|>") -> GgufChatFormat.CHATML
            template.contains("<|start_header_id|>") ||
                template.contains("<|eot_id|>") -> GgufChatFormat.LLAMA3
            template.contains("<start_of_turn>") -> GgufChatFormat.GEMMA
            template.contains("<<SYS>>") -> GgufChatFormat.LLAMA2
            template.contains("[INST]") -> GgufChatFormat.MISTRAL
            template.contains("<|user|>") -> GgufChatFormat.PHI3
            arch.startsWith("qwen") -> GgufChatFormat.CHATML
            arch.startsWith("gemma") -> GgufChatFormat.GEMMA
            arch.startsWith("mistral") || arch.startsWith("mixtral") -> GgufChatFormat.MISTRAL
            arch.startsWith("phi") -> GgufChatFormat.PHI3
            arch == "llama" -> GgufChatFormat.LLAMA2
            else -> GgufChatFormat.CHATML
        }
    }

    private fun DataInputStream.readStringValueOrSkip(type: Int): String? = when (type) {
        TYPE_STRING -> readString(MAX_STRING_BYTES)
        TYPE_ARRAY -> {
            val elementType = readUInt32().toInt()
            val count = readUInt64()
            if (count < 0 || count > MAX_ARRAY_ITEMS) {
                throw IOException("Invalid GGUF metadata array")
            }
            if (elementType == TYPE_STRING && count > 0) {
                val first = readString(MAX_STRING_BYTES)
                repeat((count - 1).toInt()) { skipString() }
                first
            } else {
                skipArrayBody(elementType, count, depth = 1)
                null
            }
        }
        else -> {
            skipValue(type)
            null
        }
    }

    private fun DataInputStream.readString(maxBytes: Long): String {
        val length = readUInt64()
        if (length < 0 || length > maxBytes) {
            throw IOException("GGUF string metadata too large")
        }
        val bytes = ByteArray(length.toInt())
        readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun DataInputStream.skipString() {
        val length = readUInt64()
        if (length < 0 || length > MAX_STRING_BYTES) {
            throw IOException("GGUF string metadata too large")
        }
        skipFully(length)
    }

    private fun DataInputStream.skipValue(type: Int, depth: Int = 0) {
        if (depth > 4) throw IOException("GGUF metadata nested too deeply")
        when (type) {
            TYPE_STRING -> skipString()
            TYPE_ARRAY -> {
                val elementType = readUInt32().toInt()
                val count = readUInt64()
                skipArrayBody(elementType, count, depth + 1)
            }
            else -> {
                val size = fixedSize(type)
                if (size < 0) throw IOException("Unknown GGUF metadata type $type")
                skipFully(size.toLong())
            }
        }
    }

    private fun DataInputStream.skipArrayBody(elementType: Int, count: Long, depth: Int) {
        if (count < 0 || count > MAX_ARRAY_ITEMS) {
            throw IOException("Invalid GGUF metadata array")
        }
        val size = fixedSize(elementType)
        if (size >= 0) {
            skipFully(size.toLong() * count)
            return
        }
        when (elementType) {
            TYPE_STRING -> repeat(count.toInt()) { skipString() }
            TYPE_ARRAY -> repeat(count.toInt()) { skipValue(TYPE_ARRAY, depth) }
            else -> throw IOException("Unknown GGUF array type $elementType")
        }
    }

    private fun DataInputStream.skipFully(bytes: Long) {
        var remaining = bytes
        while (remaining > 0) {
            val skipped = skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                if (read() < 0) throw EOFException("Truncated GGUF file")
                remaining--
            }
        }
    }

    private fun DataInputStream.readUInt32(): Long {
        val b0 = readUnsignedByte().toLong()
        val b1 = readUnsignedByte().toLong()
        val b2 = readUnsignedByte().toLong()
        val b3 = readUnsignedByte().toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun readUInt32(header: ByteArray, offset: Int): Long {
        val b0 = (header[offset].toInt() and 0xFF).toLong()
        val b1 = (header[offset + 1].toInt() and 0xFF).toLong()
        val b2 = (header[offset + 2].toInt() and 0xFF).toLong()
        val b3 = (header[offset + 3].toInt() and 0xFF).toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun DataInputStream.readUInt64(): Long {
        val low = readUInt32()
        val high = readUInt32()
        return low or (high shl 32)
    }

    private fun fixedSize(type: Int): Int = when (type) {
        0, 1, 7 -> 1
        2, 3 -> 2
        4, 5, 6 -> 4
        10, 11, 12 -> 8
        else -> -1
    }
}
