# Brain Place

Brain Place is a private, on-device AI chat app for Android. It runs GGUF language
models locally with llama.cpp and LiteRT-LM models with Google's LiteRT-LM runtime,
so conversations never leave the phone.

- **Kotlin + Jetpack Compose + Material 3**
- **English and Indonesian** UI (follows system language by default)
- **No accounts, no subscriptions, no payments, no ads**
- **Offline inference** after a model is downloaded
- **minSdk 26 / targetSdk 36** (Android 8.0+)

## Features

- **Chat** — streaming replies, Markdown/code rendering, copy reply, stop generation,
  retry after an error, and automatic conversation history trimming so the prompt
  always fits the model window.
- **Chat history** — persistent Room database; rename, reopen, or delete chats.
- **Models** — curated GGUF and LiteRT-LM recommendations from Hugging Face, download
  via Android's `DownloadManager` with progress and cancel/retry, add any direct
  `.gguf`/`.litertlm` URL, or import a local `.gguf`/`.litertlm` file from storage.
- **Settings** — system prompt, temperature, top-p, max reply length, context size
  (2048/4096), light/dark/system theme, English/Indonesian/system language, clear
  chats, reset defaults.
- **About** — explains the privacy model and that Brain Place has no payments.

## Download sources

Model files are downloaded to the app-specific external downloads directory
(`Android/data/com.ehan.brainplace/files/Download/`). No storage permission is needed
because Android's `DownloadManager` writes there on the app's behalf. Only `https://`
links to `.gguf` or `.litertlm` files are accepted; Hugging Face `/blob/` links are
converted to `/resolve/` automatically.

Curated catalog entries (verified public repositories):

| Model | Format | Quant / variant | Size | Min RAM |
| --- | --- | --- | --- | --- |
| Qwen2.5 0.5B Instruct | GGUF | Q4_K_M | ~469 MB | 4 GB |
| Qwen3 0.6B | GGUF | Q8_0 | ~610 MB | 4 GB |
| TinyLlama 1.1B Chat v1.0 | GGUF | Q4_K_M | ~638 MB | 4 GB |
| SmolLM2 1.7B Instruct | GGUF | Q4_K_M | ~0.98 GB | 6 GB |
| Qwen2.5 1.5B Instruct | GGUF | Q4_K_M | ~1.04 GB | 6 GB |
| Phi-3.5 Mini Instruct | GGUF | Q4_K_M | ~2.23 GB | 8 GB |
| Qwen3 0.6B LiteRT-LM | LiteRT-LM | Qwen3-0.6B | ~585 MB | 4 GB |
| Qwen3 1.7B LiteRT-LM | LiteRT-LM | dynamic int4 | ~0.91 GB | 6 GB |
| Gemma 4 E2B LiteRT-LM | LiteRT-LM | Gemma 4 E2B IT | ~2.41 GB | 8 GB |

## Engine notes

Inference uses two embedded runtimes:

- **GGUF** — [`io.github.fadizg.kmpai:llm:0.4.0`](https://github.com/fadizg/kmpai),
  which ships a prebuilt llama.cpp native library (arm64-v8a and x86_64, CPU only).
- **LiteRT-LM** — `com.google.ai.edge.litertlm:litertlm-android:0.20.1`. On Android
  12+ Brain Place tries the GPU backend first and falls back to CPU; older devices
  run on CPU. Only 64-bit ABIs (arm64-v8a / x86_64) are supported.

The kmpai AAR declares `minSdkVersion 26`, so the app uses **minSdk 26**.

For GGUF, the runtime uses a fixed prefill batch of 512 tokens. Before each reply,
Brain Place counts tokens for the formatted prompt (system prompt + history + user
message) and drops the oldest turns until the prompt is ≤ 500 tokens, leaving room
for the completion within the selected context size (2048 or 4096).

Prompt templates for GGUF are applied by the app (`PromptFormatter`) from detected
metadata (`general.architecture` and `tokenizer.chat_template`), supporting ChatML,
Llama 3, Gemma, Llama 2, Mistral, and Phi-3. Qwen3 reasoning blocks are stripped
when the model emits them.

For LiteRT-LM, the runtime applies the model's chat template itself: Brain Place
passes the system instruction, trimmed conversation history as structured messages,
sampler settings, and the `enable_thinking=false` extra context for Qwen3 models.
Imported files are identified by their magic header (`GGUF` vs `LITERTLM`).

## Project layout

```
app/src/main/java/com/ehan/brainplace/
  BrainPlaceApp.kt          Application + AppContainer (manual DI)
  MainActivity.kt           Single activity, Compose navigation, theme, locale wrapper
  data/
    db/                     Room entities, DAO, database (brain-place.db)
    download/               DownloadManager wrapper and URL/file helpers
    model/                  Catalog, GGUF metadata/format detection, ModelManager
    settings/               DataStore preference repository
  llm/
    LlamaEngine.kt          llama.cpp + LiteRT-LM engine wrapper (load/generate/stop)
    PromptFormatter.kt      Chat template formatting and thinking-tag stripping
  ui/
    chat/                   Chat screen and activity-scoped ChatViewModel
    chats/                  Chat history list with rename/delete
    models/                 Model list, downloads, import and add-URL dialog
    settings/               Settings screen and ViewModel
    about/                  About screen
    components/             Markdown renderer, confirm dialog, size formatting
    theme/                  Material 3 colors and theme
```

## Build

Requires JDK 17+ and Android SDK 37 (`local.properties` should point `sdk.dir` at it).

```bash
./gradlew assembleDebug
./gradlew test
./gradlew lint
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Tests

JVM unit tests cover prompt formatting, thinking-tag stripping, GGUF metadata
parsing (using synthetic GGUF files), container format detection (`GGUF` /
`LITERTLM`), and download filename/URL helpers.

## Not included

- No payments, subscriptions, Plus tiers, or paywalls — by design.
- No Hugging Face search/browse API; models are chosen from the curated list, a direct
  URL, or a local file.
- No cloud inference, sync, accounts, or analytics.
