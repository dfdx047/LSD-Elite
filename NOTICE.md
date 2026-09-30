# LSD Elite — Third-Party Notices and Licenses

This application incorporates third-party software components.
The complete license texts and attributions for these components are provided below.

---

## AI Models

### Qwen3 8B (GGUF)
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) in model card
- **Project:** https://huggingface.co/Qwen/Qwen3-8B

### Qwen3 4B (GGUF)
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) in model card
- **Project:** https://huggingface.co/Qwen/Qwen3-4B

### Qwen2.5 7B Instruct (GGUF)
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) in model card
- **Project:** https://huggingface.co/Qwen/Qwen2.5-7B-Instruct

### Qwen2.5 Coder 7B Instruct (GGUF)
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) in model card
- **Project:** https://huggingface.co/Qwen/Qwen2.5-Coder-7B-Instruct

### Qwen2.5 3B Instruct (GGUF) — Personal edition only
- **License:** Qwen Research License (personal edition only)
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) in model card
- **Project:** https://huggingface.co/Qwen/Qwen2.5-3B-Instruct
- **Note:** Not distributed in the Store edition. Personal use only.

### Qwen2.5 Coder 3B Instruct (GGUF) — Personal edition only
- **License:** Qwen Research License (personal edition only)
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) in model card
- **Project:** https://huggingface.co/Qwen/Qwen2.5-Coder-3B-Instruct
- **Note:** Not distributed in the Store edition. Personal use only.

### Stable Diffusion 2.1 (Qualcomm QNN build) — Personal edition only
- **License:** TODO(license): confirm license type and copyright holder(s) from model card/zip
- **Copyright:** TODO(copyright): confirm copyright holder(s) in model card/zip
- **Project:** https://huggingface.co/stabilityai/stable-diffusion-2-1
- **Note:** Not distributed in the Store edition. Personal use only.

---

## Software Components

### GenieX SDK (Qualcomm AI Hub)
- **License:** BSD 3-Clause License
- **Copyright:** TODO(copyright): confirm copyright holder(s) — Qualcomm AI Hub SDK
- **Project:** https://github.com/Qualcomm/ai-edge-samples
- **Note:** Redistributed with the Qualcomm AI Hub SDK under its own terms.

### llama.cpp / ggml (via GenieX)
- **License:** MIT License
- **Copyright:** TODO(copyright): confirm — The ggml authors (verify in AAR NOTICE/LICENSE)
- **Project:** https://github.com/ggerganov/llama.cpp

### Qualcomm QNN / QAIRT runtime libraries
- **License:** Qualcomm proprietary license (redistributed with SDK)
- **Copyright:** TODO(copyright): confirm copyright holder(s) — Qualcomm Technologies, Inc.
- **Note:** Bundled in the GenieX AAR; redistributed with the SDK under its own terms.

### AndroidX / Jetpack Compose / Room / DataStore / Navigation
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) and year range from POM
- **Project:** https://developer.android.com/jetpack/androidx

### Kotlin + kotlinx.coroutines
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm — JetBrains Organization (verify year range in POM)
- **Project:** https://kotlinlang.org

### OkHttp
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) and year from POM
- **Project:** https://square.github.io/okhttp/

### Coil (coil-compose, coil-video)
- **License:** Apache License 2.0
- **Copyright:** TODO(copyright): confirm exact copyright holder(s) and year range from POM
- **Project:** https://github.com/coil-kt/coil

### CLIP tokenizer vocabulary (BPE)
- **License:** MIT License
- **Copyright:** TODO(copyright): confirm origin of these files (res/raw/clip_vocab.json, clip_merges.txt)
- **Project:** https://github.com/openai/CLIP
- **Note:** Shipped in BOTH editions (in main resources).

---

## Full License Texts

See the following files in `app/src/main/assets/licenses/` for full license texts:
- `apache-2.0.txt` — Apache License 2.0
- `bsd-3-clause.txt` — BSD 3-Clause License
- `mit.txt` — MIT License

---

> **NOTE:** Items marked TODO(copyright) or TODO(license) require confirmation from the
> dependency's own metadata/NOTICE/LICENSE files before production release.