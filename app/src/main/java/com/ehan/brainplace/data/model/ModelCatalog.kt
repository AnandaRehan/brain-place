package com.ehan.brainplace.data.model

/** Container/inference format of a model file. */
enum class ModelFormat(val extension: String) {
    GGUF("gguf"),
    LITERTLM("litertlm");

    companion object {
        fun fromFileName(name: String): ModelFormat? =
            entries.firstOrNull { name.endsWith(".${it.extension}", ignoreCase = true) }

        fun fromStored(value: String?): ModelFormat =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: GGUF
    }
}

/** Prompt format used by a GGUF model, picked from its metadata. */
enum class GgufChatFormat {
    CHATML,
    LLAMA3,
    GEMMA,
    LLAMA2,
    MISTRAL,
    PHI3,
}

data class CatalogModel(
    val id: String,
    val displayName: String,
    val fileName: String,
    val repo: String,
    val sizeBytes: Long,
    val minRamGb: Int,
    val license: String,
    val descriptionEn: String,
    val descriptionId: String,
    val disableThinking: Boolean = false,
    val format: ModelFormat = ModelFormat.GGUF,
) {
    val downloadUrl: String
        get() = "https://huggingface.co/$repo/resolve/main/$fileName?download=true"
}

/**
 * Curated GGUF and LiteRT-LM models hosted on public Hugging Face repositories.
 * No account or token is needed for any of them.
 */
object ModelCatalog {
    val models: List<CatalogModel> = listOf(
        CatalogModel(
            id = "qwen2.5-0.5b-instruct",
            displayName = "Qwen2.5 0.5B Instruct",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            repo = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            sizeBytes = 491_400_032L,
            minRamGb = 4,
            license = "Apache 2.0",
            descriptionEn = "Tiny and fast. Great for quick answers on 4 GB phones.",
            descriptionId = "Kecil dan cepat. Cocok untuk jawaban singkat di HP RAM 4 GB.",
        ),
        CatalogModel(
            id = "qwen3-0.6b",
            displayName = "Qwen3 0.6B",
            fileName = "Qwen3-0.6B-Q8_0.gguf",
            repo = "Qwen/Qwen3-0.6B-GGUF",
            sizeBytes = 639_446_688L,
            minRamGb = 4,
            license = "Apache 2.0",
            descriptionEn = "Small multilingual model with fast non-thinking answers.",
            descriptionId = "Model multibahasa kecil dengan jawaban cepat tanpa mode berpikir.",
            disableThinking = true,
        ),
        CatalogModel(
            id = "tinyllama-1.1b-chat",
            displayName = "TinyLlama 1.1B Chat",
            fileName = "tinyllama-1.1b-chat-v1.0.Q4_K_M.gguf",
            repo = "TheBloke/TinyLlama-1.1B-Chat-v1.0-GGUF",
            sizeBytes = 668_788_096L,
            minRamGb = 4,
            license = "Apache 2.0",
            descriptionEn = "Lightweight English chat model. A good low-memory backup.",
            descriptionId = "Model chat ringan. Pilihan cadangan untuk RAM kecil.",
        ),
        CatalogModel(
            id = "smollm2-1.7b-instruct",
            displayName = "SmolLM2 1.7B Instruct",
            fileName = "smollm2-1.7b-instruct-q4_k_m.gguf",
            repo = "HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF",
            sizeBytes = 1_055_609_536L,
            minRamGb = 6,
            license = "Apache 2.0",
            descriptionEn = "Balanced quality and speed for everyday questions.",
            descriptionId = "Seimbang antara kualitas dan kecepatan untuk pertanyaan sehari-hari.",
        ),
        CatalogModel(
            id = "qwen2.5-1.5b-instruct",
            displayName = "Qwen2.5 1.5B Instruct",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            repo = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            sizeBytes = 1_117_320_736L,
            minRamGb = 6,
            license = "Apache 2.0",
            descriptionEn = "Better answers and stronger multilingual support. Needs more RAM.",
            descriptionId = "Jawaban lebih bagus dan multibahasa lebih kuat. Butuh RAM lebih besar.",
        ),
        CatalogModel(
            id = "phi-3.5-mini-instruct",
            displayName = "Phi-3.5 Mini Instruct",
            fileName = "Phi-3.5-mini-instruct-Q4_K_M.gguf",
            repo = "bartowski/Phi-3.5-mini-instruct-GGUF",
            sizeBytes = 2_393_232_672L,
            minRamGb = 8,
            license = "MIT",
            descriptionEn = "Smart reasoning model for phones with 8 GB RAM or more.",
            descriptionId = "Model penalaran cerdas untuk HP dengan RAM 8 GB ke atas.",
        ),
        CatalogModel(
            id = "litert-qwen3-0.6b",
            displayName = "Qwen3 0.6B LiteRT-LM",
            fileName = "Qwen3-0.6B.litertlm",
            repo = "litert-community/Qwen3-0.6B",
            sizeBytes = 613_722_264L,
            minRamGb = 4,
            license = "Apache 2.0",
            descriptionEn = "LiteRT-LM build of Qwen3 0.6B. Fast non-thinking answers on 4 GB phones.",
            descriptionId = "Versi LiteRT-LM dari Qwen3 0.6B. Jawaban cepat tanpa mode berpikir di HP RAM 4 GB.",
            disableThinking = true,
            format = ModelFormat.LITERTLM,
        ),
        CatalogModel(
            id = "litert-qwen3-1.7b",
            displayName = "Qwen3 1.7B LiteRT-LM",
            fileName = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
            repo = "litert-community/Qwen3-1.7B",
            sizeBytes = 977_184_032L,
            minRamGb = 6,
            license = "Apache 2.0",
            descriptionEn = "LiteRT-LM build of Qwen3 1.7B. Balanced speed and quality for 6 GB phones.",
            descriptionId = "Versi LiteRT-LM dari Qwen3 1.7B. Seimbang antara kecepatan dan kualitas untuk HP RAM 6 GB.",
            disableThinking = true,
            format = ModelFormat.LITERTLM,
        ),
        CatalogModel(
            id = "litert-gemma-4-e2b",
            displayName = "Gemma 4 E2B LiteRT-LM",
            fileName = "gemma-4-E2B-it.litertlm",
            repo = "litert-community/gemma-4-E2B-it-litert-lm",
            sizeBytes = 2_588_147_712L,
            minRamGb = 8,
            license = "Gemma Terms of Use",
            descriptionEn = "LiteRT-LM build of Gemma 4 E2B. Strong multilingual answers for 8 GB phones.",
            descriptionId = "Versi LiteRT-LM dari Gemma 4 E2B. Jawaban multibahasa yang kuat untuk HP RAM 8 GB.",
            format = ModelFormat.LITERTLM,
        ),
    )
}
