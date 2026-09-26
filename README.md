# LSD Elite

IA local para Android, 100% offline, feita para Snapdragon (foco no 8 Elite / 12 GB).
Desenvolvido por **DFDX047** · `com.dfdx047.lsdelite` · minSdk 31 · targetSdk 35 · Kotlin + Jetpack Compose.

## Como o app funciona

- **Boas-vindas:** na primeira abertura pergunta o nome e o objetivo principal (Conversa ou
  Programação). O app sempre abre num chat novo desse tipo.
- **Barra lateral** (como Claude/Gemini): nova conversa, gerar imagens, busca, **pastas de projeto**
  e todas as conversas. Cada conversa é uma sessão com histórico próprio (Room). Pastas têm
  instruções que valem para todas as conversas dentro delas. Renomear / mover / excluir pelo menu ⋮.
- **Seletor de modelo** no topo do chat: todos os modelos de texto, com download individual
  (vários ao mesmo tempo) e o interruptor **Pensar mais** (Qwen3).
- **Segundo plano:** respostas e imagens rodam no `GenerationManager` (escopo do app) e um serviço
  em primeiro plano mantém o processo vivo; ao terminar com o app fechado chega uma notificação
  que abre direto na conversa. Liga/desliga em Ajustes.
- **Design:** Material You flat (cores do papel de parede do sistema), sem transparências, com
  opção de **preto AMOLED**.

## Abrir e rodar

1. Abra a pasta no Android Studio e deixe o Gradle sincronizar (ou `./gradlew assembleDebug`).
2. O banco migra sozinho da v1 para a v2 — o histórico antigo é mantido.

## Motores

### Texto e código · GenieX (NPU ou GPU Snapdragon, nunca CPU)

`com.qualcomm.qti:geniex-android` roda os GGUF via llama.cpp na **GPU Adreno** (`nGpuLayers = 999`)
ou bundles QAIRT na **NPU Hexagon**. Catálogo em `ModelCatalog.kt`:

| Modelo | Tipo | Pensar mais |
|---|---|---|
| Qwen3 8B / 4B | Conversa | sim |
| Qwen 2.5 7B / 3B | Conversa | não |
| Qwen 2.5 Coder 7B / 3B | Programação | não |

### Imagens · Stable Diffusion 2.1 na NPU Hexagon (QNN)

1. Copie do SDK QAIRT para `app/src/main/jniLibs/arm64-v8a/`: `libQnnHtp.so`,
   `libQnnHtpV79Stub.so`, `libQnnHtpV79Skel.so`, `libQnnSystem.so`.
2. Tokenizer CLIP em `app/src/main/res/raw/`: `clip_vocab.json` e `clip_merges.txt`.
3. Compile a ponte `native/lsd_qnn_sd.cpp` (ver `native/README.md`) e copie
   `liblsd_qnn_sd.so` para a mesma pasta.
4. No app, baixe o "Stable Diffusion 2.1" em Ajustes → Gerenciador de modelos.

Configurações na tela de Imagens (ícone de ajustes): prompt negativo, passos, CFG e seed fixa.
Erros da NPU aparecem na tela com o motivo exato (não precisa de logcat).

## Regra de ouro: sem CPU

`HardwareGuard` verifica o SoC. Aparelhos não Snapdragon recebem motores bloqueados — não existe
fallback para CPU.

## Arquitetura

```
app/src/main/java/com/dfdx047/lsdelite/
├── ai_engine/     HardwareGuard, interfaces, motores (GenieX, QNN, simulados), serviços
├── background/    GenerationManager, GenerationService (primeiro plano), notificações
├── data/          Room (conversas, mensagens, pastas), modelos, imagens, preferências (DataStore)
├── di/            AppContainer (injeção manual)
├── model/         Chat, pastas, AiModel e ModelCatalog
├── ui/            Tema, barra lateral, componentes e telas
└── viewmodel/     Home (barra lateral), Chat, Image, Settings, Models
```
