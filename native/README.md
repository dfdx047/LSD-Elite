# Ponte nativa QNN · `liblsd_qnn_sd.so`

**Já existe um esqueleto pronto em `native/lsd_qnn_sd.cpp` + `native/CMakeLists.txt`**
com o boilerplate de carregar o backend QNN (dlopen, providers, backend/device/
context) implementado. Os trechos que faltam (tokenizer, loop do scheduler,
resolução dos grafos, decode do VAE) estão marcados com `TODO(você)` — são
específicos de como você compilou os context binaries no Qualcomm AI Hub.

Pra compilar depois de preencher os TODOs e ter o SDK QAIRT baixado:

```bash
cd native
cmake -B build \
  -DCMAKE_TOOLCHAIN_FILE=$ANDROID_NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a \
  -DQNN_SDK_ROOT=/caminho/do/qairt/<versão>
cmake --build build
cp build/liblsd_qnn_sd.so ../app/src/main/jniLibs/arm64-v8a/
```

Também copie do SDK pra essa mesma pasta `app/src/main/jniLibs/arm64-v8a/`:
`libQnnHtp.so`, `libQnnHtpV<X>Skel.so`, `libQnnHtpV<X>Stub.so`, `libQnnSystem.so`
(o `<X>` depende da geração do Hexagon do seu chip — confira no SDK).

Contrato JNI esperado por `com.dfdx047.lsdelite.ai_engine.QnnDiffusionEngine`
(já implementado em `lsd_qnn_sd.cpp` para o bundle oficial SD 2.1 w8a16 do 8 Elite):

```cpp
// Abre o backend HTP (caminho absoluto da libQnnHtp.so), carrega text_encoder.bin,
// unet.bin e vae.bin de modelDir (ou de uma subpasta) e o tokenizer CLIP de tokenizerDir.
// Em erro, lança RuntimeException com o motivo (o app mostra na tela).
jlong nativeInit(JNIEnv*, jobject, jstring modelDir, jstring backendLibPath, jstring tokenizerDir);

// Tokeniza prompt e prompt negativo, roda o text encoder, `steps` passos do scheduler
// Euler (UNet 2x por passo, classifier-free guidance com `guidanceScale`) e o VAE.
// Chama callback.onStep(step, total). Devolve 512*512 pixels ARGB, ou null se cancelado.
jintArray nativeGenerate(JNIEnv*, jobject, jlong handle, jstring prompt, jstring negativePrompt,
                         jint steps, jfloat guidanceScale, jlong seed, jobject callback);

void nativeCancel(JNIEnv*, jobject, jlong handle);
void nativeRelease(JNIEnv*, jobject, jlong handle);
```

Notas:
- O `_1` no nome JNI é o escape do `_` em `ai_engine`.
- Só o backend **HTP** (`libQnnHtp.so`); o backend CPU nunca é carregado.
- A `libQnnHtpV79Skel.so` roda dentro da DSP: o Kotlin define `ADSP_LIBRARY_PATH`
  apontando para a pasta de libs nativas do app antes do `nativeInit` — sem isso a NPU não abre.
- Tokenizer: `app/src/main/res/raw/clip_vocab.json` e `clip_merges.txt`
  (mesmos arquivos de `openai/clip-vit-base-patch32`).
