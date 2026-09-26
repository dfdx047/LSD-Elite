# LSD Elite — o que pode ir para a versão paga

Duas edições do mesmo código (`app/build.gradle.kts`, flavor `edition`):

| Edição | Build | Para quem | Modelos |
|---|---|---|---|
| **personal** | `./gradlew assemblePersonalDebug` | só você | todos |
| **store** | `./gradlew assembleStoreRelease` | Play Store | só os marcados ✅ abaixo |

A filtragem é automática: `AiModel.commercialUse` + `BuildConfig.COMMERCIAL_EDITION`.

## Modelos de texto e código

| Modelo | Licença | Pode vender? |
|---|---|---|
| Qwen3 8B | Apache-2.0 | ✅ |
| Qwen3 4B | Apache-2.0 | ✅ |
| Qwen 2.5 7B Instruct | Apache-2.0 | ✅ |
| Qwen 2.5 Coder 7B | Apache-2.0 | ✅ |
| Qwen 2.5 3B Instruct | Qwen Research | ❌ (só pessoal) |
| Qwen 2.5 Coder 3B | Qwen Research | ❌ (só pessoal) |

Apache-2.0 exige: manter o aviso de licença e atribuição (tela "Sobre → Licenças").

## Imagens

| Modelo | Licença | Pode vender? |
|---|---|---|
| Stable Diffusion 2.1 (binários QNN da Qualcomm AI Hub) | pesos: CreativeML Open RAIL++-M; binários compilados: "other" (Qualcomm) | ❌ até confirmar com a Qualcomm |
| Modelos do local-dream (xororz) | CC BY-NC 4.0 | ❌ nunca (nem código, nem conversões) |

Com isso a edição **store sai sem imagens** (a tela e o atalho somem sozinhos).
Caminho para ter imagens na versão paga: converter nós mesmos um SD 1.5/2.1 com licença
OpenRAIL (que permite uso comercial, com as restrições de uso repassadas nos termos do app)
usando o `qai_hub_models` e aceitar os termos de uso do AI Hub para distribuição.

## Modo Live (voz)

| Parte | Solução | Pode vender? |
|---|---|---|
| Voz → texto | `SpeechRecognizer` on-device do Android | ✅ (serviço do sistema) |
| Texto → voz (masc./fem.) | `TextToSpeech` do sistema (vozes Google instaladas) | ✅ (serviço do sistema) |
| Vozes Piper embutidas | varia por voz (várias são CC BY-NC) | ❌ não embutir sem checar voz a voz |

→ O Live mode pode entrar nas duas edições usando o TTS do sistema.

## Pendências antes de publicar (bloqueiam a venda se derem "não")

- [ ] **GenieX SDK** (`com.qualcomm.qti:geniex-android`): ler os termos de redistribuição comercial.
- [ ] **Runtime QNN/QAIRT** (`libQnnHtp*.so`): confirmar a licença de redistribuição dentro de APK pago.
- [ ] Tela "Licenças de terceiros" (Apache-2.0, Room, OkHttp, Coil…).
- [ ] Política de privacidade (mesmo 100% offline, a Play exige; declarar "nenhum dado coletado").
- [ ] Declaração do foreground service `specialUse` no Play Console (vídeo curto mostrando a geração em segundo plano).

## Preço sugerido

Apps de IA offline pagos na Play costumam custar €3,99–€9,99 em compra única. Sugestão:
**€5,99 de compra única** (€4,99 na promoção de lançamento). Justificativa: não há custo de
servidor por usuário, então compra única funciona; acima de €6,99 a conversão cai muito numa
categoria dominada por apps grátis com assinatura. A Google fica com 15% (primeiro US$ 1 mi/ano).
