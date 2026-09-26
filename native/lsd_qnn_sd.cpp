// ---------------------------------------------------------------------------
// LSD Elite — ponte JNI para Stable Diffusion 2.1 na NPU Hexagon via QNN HTP.
//
// Pipeline completo para o bundle oficial da Qualcomm
// (stable_diffusion_v2_1-qnn_context_binary-w8a16-qualcomm_snapdragon_8_elite_for_galaxy):
//   - 3 context binaries separados (text_encoder.bin / unet.bin / vae.bin),
//     cada um com 1 grafo QNN: "stable_diffusion_v2_1_text_encoder" /
//     "stable_diffusion_v2_1_unet" / "stable_diffusion_v2_1_vae"
//     (nomes confirmados via `qnn-context-binary-utility --context_binary=...`).
//   - Tokenizer CLIP (byte-level BPE) lendo vocab.json/merges.txt de `tokenizerDir`.
//   - Scheduler Euler discreto (o mesmo do Stable Diffusion 2.1 padrão:
//     beta schedule "scaled_linear", 1000 passos de treino), com
//     classifier-free guidance (UNet rodado 2x por passo: com e sem prompt).
//
// IMPORTANTE — API QNN: os nomes de campos/enums abaixo (Qnn_Tensor_t v2,
// QNN_DATATYPE_UFIXED_POINT_16, graphRetrieve/graphExecute) seguem a API
// pública documentada do QNN 2.x. Se o compilador reclamar de campo ou enum
// inexistente, abra <QNN_SDK_ROOT>/include/QNN/QnnTypes.h e QnnGraph.h e
// ajusta o nome — a estrutura de alto nível do pipeline (tokenizer → text
// encoder ×2 → loop Euler do UNet com CFG → VAE) está correta independente
// disso, é só questão de bater o nome exato do campo com essa versão do SDK.
//
// Contrato JNI (ver native/README.md e QnnDiffusionEngine.kt):
//   nativeInit(modelDir, backendLibPath, tokenizerDir) -> handle (lança RuntimeException com o motivo em erro)
//   nativeGenerate(handle, prompt, negativePrompt, steps, guidanceScale, seed, flags, callback)
//       -> pixels ARGB, ou null se cancelado (lança RuntimeException em erro)
//   nativeCancel(handle)
//   nativeRelease(handle)
// ---------------------------------------------------------------------------

#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <dirent.h>
#include <sys/stat.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <cctype>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <memory>
#include <random>
#include <sstream>
#include <string>
#include <unordered_map>
#include <vector>

#include "QnnInterface.h"
#include "QnnBackend.h"
#include "QnnDevice.h"
#include "QnnContext.h"
#include "QnnGraph.h"

#define LOG_TAG "lsd_qnn_sd"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int kImageSize = 512;
constexpr int kSeqLen = 77;
constexpr int kEmbedDim = 1024;
constexpr int kLatentSide = 64;
constexpr int kLatentCh = 4;
constexpr int kLatentCount = kLatentSide * kLatentSide * kLatentCh;  // 16384
// O grafo "vae" do bundle da Qualcomm já faz latent/0.18215 internamente e já
// devolve a imagem em [0,1] (quantização da saída cobre exatamente 0..1).
// Se um dia trocar por um VAE "cru", mude para 1/0.18215 e remapeie a saída.
constexpr float kVaeInputScale = 1.0f;
constexpr int32_t kClipBosId = 49406;
constexpr int32_t kClipEosId = 49407;
// SD 2.x usa o tokenizer do OpenCLIP, que completa com "!" (id 0) depois do EOS
// — diferente do CLIP do SD 1.x, que repete o EOS.
constexpr int32_t kClipPadId = 0;

// IDs dos tensores de entrada/saída gravados nos context binaries (qnn-context-binary-utility).
constexpr uint32_t kIdTokens = 2;           // text_encoder: tokens
constexpr uint32_t kIdTextEmbedding = 1505; // text_encoder: text_embedding
constexpr uint32_t kIdTimestep = 1;         // unet: timestep
constexpr uint32_t kIdUnetLatent = 20;      // unet: latent
constexpr uint32_t kIdTextEmb = 229;        // unet: text_emb
constexpr uint32_t kIdOutputLatent = 12793; // unet: output_latent
constexpr uint32_t kIdVaeLatent = 1;        // vae: latent
constexpr uint32_t kIdImage = 434;          // vae: image

// ---------------------------------------------------------------------------
// Quantização linear uint16 (asymmetric): valor_real = (q - zero_point) * scale
// ---------------------------------------------------------------------------
struct QuantParams {
    float scale;
    int32_t zeroPoint;
};

inline float dequantizeU16(uint16_t v, const QuantParams& q) {
    return (static_cast<int32_t>(v) - q.zeroPoint) * q.scale;
}

inline uint16_t quantizeU16(float v, const QuantParams& q) {
    int32_t iv = static_cast<int32_t>(std::lround(v / q.scale)) + q.zeroPoint;
    iv = std::clamp(iv, 0, 65535);
    return static_cast<uint16_t>(iv);
}

std::string utf8Encode(int codepoint) {
    std::string s;
    if (codepoint < 0x80) {
        s += static_cast<char>(codepoint);
    } else if (codepoint < 0x800) {
        s += static_cast<char>(0xC0 | (codepoint >> 6));
        s += static_cast<char>(0x80 | (codepoint & 0x3F));
    } else {
        s += static_cast<char>(0xE0 | (codepoint >> 12));
        s += static_cast<char>(0x80 | ((codepoint >> 6) & 0x3F));
        s += static_cast<char>(0x80 | (codepoint & 0x3F));
    }
    return s;
}

// ---------------------------------------------------------------------------
// Tokenizer CLIP (byte-level BPE, igual ao usado por todo checkpoint CLIP —
// mesmo vocab.json/merges.txt do openai/clip-vit-base-patch32 no HuggingFace).
//
// Simplificação assumida: a divisão em "palavras" aqui é mais simples que o
// regex oficial do CLIP (que trata contrações como "it's" como 2 tokens
// próprios) — para prompts comuns em PT/EN o resultado prático é equivalente,
// mas contrações em inglês podem tokenizar de forma levemente diferente.
// ---------------------------------------------------------------------------
class ClipTokenizer {
public:
    bool load(const std::string& vocabPath, const std::string& mergesPath) {
        buildByteEncoder();
        if (!loadVocabJson(vocabPath)) {
            LOGE("Falha lendo vocab.json em %s", vocabPath.c_str());
            return false;
        }
        if (!loadMerges(mergesPath)) {
            LOGE("Falha lendo merges.txt em %s", mergesPath.c_str());
            return false;
        }
        LOGI("Tokenizer CLIP carregado: %zu tokens no vocab, %zu merges", vocab_.size(), bpeRanks_.size());
        return true;
    }

    std::vector<int32_t> encode(const std::string& text, int maxLen) const {
        std::string lower = toLower(text);
        auto words = splitWords(lower);

        std::vector<int32_t> ids;
        ids.push_back(kClipBosId);
        for (const auto& w : words) {
            if (static_cast<int>(ids.size()) >= maxLen - 1) break;
            std::vector<std::string> symbols;
            symbols.reserve(w.size());
            for (unsigned char b : w) symbols.push_back(byteEncoder_[b]);
            if (symbols.empty()) continue;
            symbols.back() += "</w>";

            auto merged = bpeMerge(std::move(symbols));
            for (auto& tok : merged) {
                if (static_cast<int>(ids.size()) >= maxLen - 1) break;
                auto it = vocab_.find(tok);
                if (it != vocab_.end()) ids.push_back(it->second);
            }
        }
        ids.push_back(kClipEosId);
        while (static_cast<int>(ids.size()) < maxLen) ids.push_back(kClipPadId);
        if (static_cast<int>(ids.size()) > maxLen) ids.resize(maxLen);
        return ids;
    }

private:
    std::array<std::string, 256> byteEncoder_;
    std::unordered_map<std::string, int32_t> vocab_;
    std::unordered_map<std::string, int32_t> bpeRanks_;  // chave: primeiro + '\x01' + segundo

    void buildByteEncoder() {
        auto printable = [](int b) {
            return (b >= 33 && b <= 126) || (b >= 161 && b <= 172) || (b >= 174 && b <= 255);
        };
        std::vector<int> bs;
        for (int b = 0; b < 256; b++)
            if (printable(b)) bs.push_back(b);
        std::vector<int> cs = bs;
        std::vector<bool> present(256, false);
        for (int b : bs) present[b] = true;
        int n = 0;
        for (int b = 0; b < 256; b++) {
            if (!present[b]) {
                bs.push_back(b);
                cs.push_back(256 + n);
                n++;
            }
        }
        for (size_t i = 0; i < bs.size(); i++) byteEncoder_[bs[i]] = utf8Encode(cs[i]);
    }

    bool loadVocabJson(const std::string& path) {
        std::ifstream f(path, std::ios::binary);
        if (!f) return false;
        std::string content((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
        size_t i = 0, n = content.size();
        auto skipWs = [&] {
            while (i < n && std::isspace(static_cast<unsigned char>(content[i]))) i++;
        };
        auto parseString = [&]() -> std::string {
            std::string out;
            i++;  // skip "
            while (i < n && content[i] != '"') {
                char c = content[i];
                if (c == '\\' && i + 1 < n) {
                    char e = content[i + 1];
                    switch (e) {
                        case '"': out += '"'; i += 2; break;
                        case '\\': out += '\\'; i += 2; break;
                        case '/': out += '/'; i += 2; break;
                        case 'n': out += '\n'; i += 2; break;
                        case 't': out += '\t'; i += 2; break;
                        case 'u':
                            if (i + 5 < n) {
                                int cp = std::stoi(content.substr(i + 2, 4), nullptr, 16);
                                out += utf8Encode(cp);
                                i += 6;
                            } else {
                                i++;
                            }
                            break;
                        default: out += e; i += 2; break;
                    }
                } else {
                    out += c;
                    i++;
                }
            }
            i++;  // skip closing "
            return out;
        };
        skipWs();
        if (i >= n || content[i] != '{') return false;
        i++;
        skipWs();
        while (i < n && content[i] != '}') {
            skipWs();
            if (i >= n || content[i] != '"') break;
            std::string key = parseString();
            skipWs();
            if (i < n && content[i] == ':') i++;
            skipWs();
            size_t start = i;
            while (i < n && (std::isdigit(static_cast<unsigned char>(content[i])) || content[i] == '-')) i++;
            if (i > start) vocab_[key] = std::stoi(content.substr(start, i - start));
            skipWs();
            if (i < n && content[i] == ',') {
                i++;
                skipWs();
            }
        }
        return !vocab_.empty();
    }

    bool loadMerges(const std::string& path) {
        std::ifstream f(path);
        if (!f) return false;
        std::string line;
        int rank = 0;
        bool first = true;
        while (std::getline(f, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (first) {
                first = false;
                if (!line.empty() && line[0] == '#') continue;
            }
            if (line.empty()) continue;
            size_t sp = line.find(' ');
            if (sp == std::string::npos) continue;
            bpeRanks_[line.substr(0, sp) + "\x01" + line.substr(sp + 1)] = rank++;
        }
        return !bpeRanks_.empty();
    }

    std::vector<std::string> bpeMerge(std::vector<std::string> word) const {
        if (word.size() < 2) return word;
        while (true) {
            int bestRank = INT32_MAX;
            size_t bestIdx = std::string::npos;
            for (size_t k = 0; k + 1 < word.size(); k++) {
                auto it = bpeRanks_.find(word[k] + "\x01" + word[k + 1]);
                if (it != bpeRanks_.end() && it->second < bestRank) {
                    bestRank = it->second;
                    bestIdx = k;
                }
            }
            if (bestIdx == std::string::npos) break;
            std::vector<std::string> merged;
            merged.reserve(word.size());
            size_t k = 0;
            while (k < word.size()) {
                if (k == bestIdx) {
                    merged.push_back(word[k] + word[k + 1]);
                    k += 2;
                } else {
                    merged.push_back(word[k]);
                    k += 1;
                }
            }
            word = std::move(merged);
            if (word.size() < 2) break;
        }
        return word;
    }

    static std::string toLower(const std::string& s) {
        std::string out = s;
        for (auto& c : out) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
        return out;
    }

    static std::vector<std::string> splitWords(const std::string& text) {
        std::vector<std::string> words;
        size_t i = 0, n = text.size();
        while (i < n) {
            unsigned char c = text[i];
            if (std::isspace(c)) {
                i++;
                continue;
            }
            if (std::isalnum(c)) {
                size_t start = i;
                while (i < n && std::isalnum(static_cast<unsigned char>(text[i]))) i++;
                words.push_back(text.substr(start, i - start));
            } else if (c & 0x80) {
                size_t start = i;
                i++;
                while (i < n && (static_cast<unsigned char>(text[i]) & 0xC0) == 0x80) i++;
                words.push_back(text.substr(start, i - start));
            } else {
                words.push_back(std::string(1, static_cast<char>(c)));
                i++;
            }
        }
        return words;
    }
};

// ---------------------------------------------------------------------------
// Sessão QNN: 3 context binaries separados (um grafo cada) + tokenizer.
// ---------------------------------------------------------------------------
struct QnnSession {
    void* backendLibHandle = nullptr;
    const QNN_INTERFACE_VER_TYPE* iface = nullptr;

    Qnn_BackendHandle_t backendHandle = nullptr;
    Qnn_DeviceHandle_t deviceHandle = nullptr;

    Qnn_ContextHandle_t textEncoderContext = nullptr;
    Qnn_ContextHandle_t unetContext = nullptr;
    Qnn_ContextHandle_t vaeContext = nullptr;

    Qnn_GraphHandle_t textEncoderGraph = nullptr;
    Qnn_GraphHandle_t unetGraph = nullptr;
    Qnn_GraphHandle_t vaeGraph = nullptr;

    ClipTokenizer tokenizer;
    std::atomic<bool> cancelRequested{false};
};

std::vector<QnnSession*>& sessionRegistry() {
    static std::vector<QnnSession*> registry;
    return registry;
}

std::string jstringToStd(JNIEnv* env, jstring s) {
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

// Devolve "" em sucesso ou a mensagem de erro.
std::string loadQnnInterface(const std::string& backendLibName, QnnSession* session) {
    session->backendLibHandle = dlopen(backendLibName.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!session->backendLibHandle) {
        const char* e = dlerror();
        return "Não consegui abrir " + backendLibName + ": " + (e ? e : "erro desconhecido");
    }

    using GetProvidersFn = Qnn_ErrorHandle_t (*)(const QnnInterface_t***, uint32_t*);
    auto getProviders = reinterpret_cast<GetProvidersFn>(
        dlsym(session->backendLibHandle, "QnnInterface_getProviders"));
    if (!getProviders) return "QnnInterface_getProviders não encontrado em " + backendLibName;

    const QnnInterface_t** providers = nullptr;
    uint32_t numProviders = 0;
    if (getProviders(&providers, &numProviders) != QNN_SUCCESS || numProviders == 0) {
        return "Nenhum provider QNN disponível em " + backendLibName;
    }

    for (uint32_t i = 0; i < numProviders; i++) {
        const auto& v = providers[i]->apiVersion.coreApiVersion;
        if (v.major == QNN_API_VERSION_MAJOR) {
            session->iface = &providers[i]->QNN_INTERFACE_VER_NAME;
            return "";
        }
    }
    return "Versão da libQnnHtp.so incompatível com os headers usados na compilação "
           "(copie as libs do mesmo SDK QAIRT usado no CMake)";
}

std::vector<uint8_t> readFile(const std::string& path) {
    std::vector<uint8_t> buffer;
    FILE* f = fopen(path.c_str(), "rb");
    if (!f) return buffer;
    fseek(f, 0, SEEK_END);
    long size = ftell(f);
    fseek(f, 0, SEEK_SET);
    buffer.resize(static_cast<size_t>(size));
    if (fread(buffer.data(), 1, buffer.size(), f) != buffer.size()) buffer.clear();
    fclose(f);
    return buffer;
}

// Acha `filename` direto em `root` ou dentro de uma subpasta de `root` (o
// ModelRepository do app extrai o zip preservando a pasta interna dele).
std::string findFile(const std::string& root, const std::string& filename) {
    std::string direct = root + "/" + filename;
    struct stat st{};
    if (stat(direct.c_str(), &st) == 0) return direct;

    DIR* d = opendir(root.c_str());
    if (!d) return "";
    std::string found;
    struct dirent* entry;
    while ((entry = readdir(d)) != nullptr) {
        std::string name = entry->d_name;
        if (name == "." || name == "..") continue;
        std::string sub = root + "/" + name;
        struct stat sst{};
        if (stat(sub.c_str(), &sst) == 0 && S_ISDIR(sst.st_mode)) {
            std::string candidate = sub + "/" + filename;
            if (stat(candidate.c_str(), &st) == 0) {
                found = candidate;
                break;
            }
        }
    }
    closedir(d);
    return found;
}

// O QNN identifica as entradas/saídas de um grafo pré-compilado pelo ID numérico gravado no
// context binary (não pelo nome) — com id 0 o graphExecute falha com 0x1774. IDs e
// quantização conferidos com `qnn-context-binary-utility` + metadata.json do bundle.
Qnn_Tensor_t makeTensor(uint32_t id, const char* name, Qnn_TensorType_t type, Qnn_DataType_t dtype,
                         std::vector<uint32_t>& dims, void* data, size_t dataSize,
                         const QuantParams* quant = nullptr) {
    Qnn_Tensor_t t{};
    t.version = QNN_TENSOR_VERSION_2;
    t.v2.id = id;
    t.v2.name = name;
    t.v2.type = type;
    t.v2.dataFormat = QNN_TENSOR_DATA_FORMAT_FLAT_BUFFER;
    t.v2.dataType = dtype;
    if (quant != nullptr) {
        // Convenção QNN: valor = (q + offset) * scale  →  offset = -zero_point
        t.v2.quantizeParams.encodingDefinition = QNN_DEFINITION_DEFINED;
        t.v2.quantizeParams.quantizationEncoding = QNN_QUANTIZATION_ENCODING_SCALE_OFFSET;
        t.v2.quantizeParams.scaleOffsetEncoding.scale = quant->scale;
        t.v2.quantizeParams.scaleOffsetEncoding.offset = -quant->zeroPoint;
    }
    t.v2.rank = static_cast<uint32_t>(dims.size());
    t.v2.dimensions = dims.data();
    t.v2.memType = QNN_TENSORMEMTYPE_RAW;
    t.v2.clientBuf.data = data;
    t.v2.clientBuf.dataSize = static_cast<uint32_t>(dataSize);
    return t;
}

std::string hexCode(Qnn_ErrorHandle_t err) {
    char buf[32];
    snprintf(buf, sizeof(buf), "0x%llx", static_cast<unsigned long long>(err));
    return buf;
}

// Lança RuntimeException no lado Kotlin com a mensagem exata — o app mostra
// isso na tela, então dá pra diagnosticar sem logcat.
void throwJava(JNIEnv* env, const std::string& msg) {
    LOGE("%s", msg.c_str());
    if (env->ExceptionCheck()) return;
    jclass cls = env->FindClass("java/lang/RuntimeException");
    if (cls) env->ThrowNew(cls, msg.c_str());
}

void destroySession(QnnSession* session) {
    if (!session) return;
    if (session->iface) {
        if (session->textEncoderContext) session->iface->contextFree(session->textEncoderContext, nullptr);
        if (session->unetContext) session->iface->contextFree(session->unetContext, nullptr);
        if (session->vaeContext) session->iface->contextFree(session->vaeContext, nullptr);
        if (session->deviceHandle) session->iface->deviceFree(session->deviceHandle);
        if (session->backendHandle) session->iface->backendFree(session->backendHandle);
    }
    if (session->backendLibHandle) dlclose(session->backendLibHandle);
    delete session;
}

// Devolve "" em sucesso ou a mensagem de erro.
std::string runGraph(const QnnSession* session, Qnn_GraphHandle_t graph, const char* label,
                     std::vector<Qnn_Tensor_t>& inputs, std::vector<Qnn_Tensor_t>& outputs) {
    auto err = session->iface->graphExecute(graph, inputs.data(), static_cast<uint32_t>(inputs.size()),
                                             outputs.data(), static_cast<uint32_t>(outputs.size()),
                                             nullptr, nullptr);
    if (err != QNN_SUCCESS) return std::string("Execução do grafo ") + label + " falhou (" + hexCode(err) + ")";
    return "";
}

// Devolve "" em sucesso ou a mensagem de erro.
std::string loadContextGraph(QnnSession* session, const std::string& modelDir, const char* fileName,
                              const char* graphName, Qnn_ContextHandle_t* ctxOut, Qnn_GraphHandle_t* graphOut) {
    std::string path = findFile(modelDir, fileName);
    if (path.empty()) return std::string("Arquivo ") + fileName + " não encontrado em " + modelDir;
    auto blob = readFile(path);
    if (blob.empty()) return std::string("Falha lendo ") + path;
    auto err = session->iface->contextCreateFromBinary(session->backendHandle, session->deviceHandle, nullptr,
                                                        blob.data(), blob.size(), ctxOut, nullptr);
    if (err != QNN_SUCCESS) {
        return std::string("Falha ao carregar ") + fileName + " na NPU (" + hexCode(err) +
               "). O context binary é do Snapdragon 8 Elite (HTP v79) — confira se o aparelho é 8 Elite.";
    }
    err = session->iface->graphRetrieve(*ctxOut, graphName, graphOut);
    if (err != QNN_SUCCESS) return std::string("Grafo '") + graphName + "' não encontrado (" + hexCode(err) + ")";
    return "";
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_dfdx047_lsdelite_ai_1engine_QnnDiffusionEngine_nativeInit(
    JNIEnv* env, jobject /*thiz*/, jstring modelDir, jstring backendLib, jstring tokenizerDir) {

    std::string modelDirStr = jstringToStd(env, modelDir);
    std::string backendLibStr = jstringToStd(env, backendLib);
    std::string tokenizerDirStr = jstringToStd(env, tokenizerDir);

    auto* session = new QnnSession();
    auto fail = [&](const std::string& msg) -> jlong {
        destroySession(session);
        throwJava(env, msg);
        return 0;
    };

    std::string err = loadQnnInterface(backendLibStr, session);
    if (!err.empty()) return fail(err);

    auto qerr = session->iface->backendCreate(nullptr, nullptr, &session->backendHandle);
    if (qerr != QNN_SUCCESS) return fail("backendCreate do QNN HTP falhou (" + hexCode(qerr) + ")");

    qerr = session->iface->deviceCreate(nullptr, nullptr, &session->deviceHandle);
    if (qerr != QNN_SUCCESS) {
        return fail("Não consegui abrir a NPU Hexagon (deviceCreate " + hexCode(qerr) +
                    "). Normalmente é a libQnnHtpV79Skel.so fora de jniLibs/arm64-v8a ou o "
                    "ADSP_LIBRARY_PATH não apontando para ela.");
    }

    err = loadContextGraph(session, modelDirStr, "text_encoder.bin", "stable_diffusion_v2_1_text_encoder",
                           &session->textEncoderContext, &session->textEncoderGraph);
    if (!err.empty()) return fail(err);
    err = loadContextGraph(session, modelDirStr, "unet.bin", "stable_diffusion_v2_1_unet",
                           &session->unetContext, &session->unetGraph);
    if (!err.empty()) return fail(err);
    err = loadContextGraph(session, modelDirStr, "vae.bin", "stable_diffusion_v2_1_vae",
                           &session->vaeContext, &session->vaeGraph);
    if (!err.empty()) return fail(err);

    if (!session->tokenizer.load(tokenizerDirStr + "/vocab.json", tokenizerDirStr + "/merges.txt")) {
        return fail("Tokenizer CLIP inválido em " + tokenizerDirStr +
                    " (confira res/raw/clip_vocab.json e res/raw/clip_merges.txt)");
    }

    LOGI("QNN HTP inicializado (3 grafos + tokenizer CLIP) para %s", modelDirStr.c_str());
    sessionRegistry().push_back(session);
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_dfdx047_lsdelite_ai_1engine_QnnDiffusionEngine_nativeGenerate(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jstring prompt, jstring negativePrompt,
    jint steps, jfloat guidanceScale, jlong seed, jint flags, jobject callback) {

    auto* session = reinterpret_cast<QnnSession*>(handle);
    if (!session) {
        throwJava(env, "Modelo de difusão não carregado");
        return nullptr;
    }
    if (steps < 1) steps = 1;
    // Diagnóstico (Ajustes de imagem → Avançado): bit0 = modelo prevê "v" em vez de ruído;
    // bit1 = dividir o latente por 0.18215 antes do VAE (VAE sem a escala embutida).
    const bool vPrediction = (flags & 1) != 0;
    const float vaeInputScale = (flags & 2) != 0 ? 1.0f / 0.18215f : kVaeInputScale;
    // O awaitClose do Kotlin chama nativeCancel ao fim de TODA geração (inclusive
    // as que terminam normalmente) — então zera a flag aqui no começo.
    session->cancelRequested = false;

    std::string promptStr = jstringToStd(env, prompt);
    std::string negativeStr = jstringToStd(env, negativePrompt);
    jclass callbackClass = env->GetObjectClass(callback);
    jmethodID onStep = env->GetMethodID(callbackClass, "onStep", "(II)V");

    // Parâmetros de quantização de cada tensor — do metadata.json do bundle
    // oficial "stable_diffusion_v2_1-qnn_context_binary-w8a16-qualcomm_snapdragon_8_elite_for_galaxy".
    const QuantParams qTextEmbOut{0.0003611861611716449f, 25953};
    const QuantParams qUnetTimestep{0.014511330053210258f, 0};
    const QuantParams qUnetLatentIn{0.00039352630847133696f, 36942};
    const QuantParams qUnetTextEmbIn{0.0003388274344615638f, 23954};
    const QuantParams qUnetLatentOut{0.00032439929782412946f, 26599};
    const QuantParams qVaeLatentIn{0.00041641038842499256f, 34999};
    const QuantParams qVaeImageOut{1.5259021893143654e-05f, 0};

    std::string graphErr;

    // ---- 1) Tokeniza prompt + prompt negativo (o "incondicional" do CFG) ----
    auto condTokens = session->tokenizer.encode(promptStr, kSeqLen);
    auto uncondTokens = session->tokenizer.encode(negativeStr, kSeqLen);

    auto runTextEncoder = [&](std::vector<int32_t>& tokens) -> std::vector<uint16_t> {
        std::vector<uint32_t> tokDims{1, kSeqLen};
        std::vector<uint32_t> embDims{1, kSeqLen, kEmbedDim};
        std::vector<uint16_t> outBuf(kSeqLen * kEmbedDim);

        auto in = makeTensor(kIdTokens, "tokens", QNN_TENSOR_TYPE_APP_WRITE, QNN_DATATYPE_INT_32, tokDims,
                              tokens.data(), tokens.size() * sizeof(int32_t));
        auto out = makeTensor(kIdTextEmbedding, "text_embedding", QNN_TENSOR_TYPE_APP_READ, QNN_DATATYPE_UFIXED_POINT_16,
                               embDims, outBuf.data(), outBuf.size() * sizeof(uint16_t), &qTextEmbOut);
        std::vector<Qnn_Tensor_t> ins{in};
        std::vector<Qnn_Tensor_t> outs{out};
        if (graphErr.empty()) graphErr = runGraph(session, session->textEncoderGraph, "text_encoder", ins, outs);

        // A escala de saída do text encoder é diferente da escala de entrada do
        // UNet — dequantiza e requantiza.
        std::vector<uint16_t> q(outBuf.size());
        for (size_t i = 0; i < outBuf.size(); i++) q[i] = quantizeU16(dequantizeU16(outBuf[i], qTextEmbOut), qUnetTextEmbIn);
        return q;
    };

    auto condEmbQ = runTextEncoder(condTokens);
    auto uncondEmbQ = runTextEncoder(uncondTokens);
    if (!graphErr.empty()) {
        throwJava(env, graphErr);
        return nullptr;
    }

    // ---- 2) Scheduler Euler discreto, config do SD 2.1-base:
    //         scaled_linear, 1000 passos de treino, timestep_spacing "leading", steps_offset 1.
    //         (Com 20 passos isso dá 951, 901, …, 1 — exatamente a faixa em que o
    //         tensor "timestep" do UNet foi quantizado: 65535 × 0.01451 ≈ 951.)
    constexpr int kTrainSteps = 1000;
    constexpr double kBetaStart = 0.00085, kBetaEnd = 0.012;
    std::vector<double> trainSigmas(kTrainSteps);
    {
        double cum = 1.0;
        double sqrtStart = std::sqrt(kBetaStart), sqrtEnd = std::sqrt(kBetaEnd);
        for (int t = 0; t < kTrainSteps; t++) {
            double frac = static_cast<double>(t) / (kTrainSteps - 1);
            double sqrtBeta = sqrtStart + frac * (sqrtEnd - sqrtStart);
            cum *= (1.0 - sqrtBeta * sqrtBeta);
            trainSigmas[t] = std::sqrt((1.0 - cum) / cum);
        }
    }
    const int stepRatio = std::max(1, kTrainSteps / steps);
    std::vector<double> timesteps(steps);
    std::vector<double> sigmas(steps + 1);
    for (int i = 0; i < steps; i++) {
        int t = std::min((steps - 1 - i) * stepRatio + 1, kTrainSteps - 1);
        timesteps[i] = t;
        sigmas[i] = trainSigmas[t];
    }
    sigmas[steps] = 0.0;
    const double initNoiseSigma = std::sqrt(sigmas[0] * sigmas[0] + 1.0);

    // ---- 3) Latent inicial: ruído gaussiano determinístico (seed) ----
    std::mt19937_64 rng(static_cast<uint64_t>(seed));
    std::normal_distribution<float> gauss(0.0f, 1.0f);
    std::vector<float> latent(kLatentCount);
    for (auto& v : latent) v = gauss(rng) * static_cast<float>(initNoiseSigma);

    auto runUnet = [&](const std::vector<float>& latentIn, double sigma, double timestep,
                        std::vector<uint16_t>& embQ) -> std::vector<float> {
        // scale_model_input do Euler: latent / sqrt(sigma² + 1)
        float denom = static_cast<float>(std::sqrt(sigma * sigma + 1.0));
        std::vector<uint16_t> latentQ(latentIn.size());
        for (size_t i = 0; i < latentIn.size(); i++) latentQ[i] = quantizeU16(latentIn[i] / denom, qUnetLatentIn);
        uint16_t timestepQ = quantizeU16(static_cast<float>(timestep), qUnetTimestep);

        std::vector<uint32_t> latentDims{1, kLatentSide, kLatentSide, kLatentCh};
        std::vector<uint32_t> embDims{1, kSeqLen, kEmbedDim};
        std::vector<uint32_t> tsDims{1, 1};
        std::vector<uint16_t> outBuf(kLatentCount);

        auto inTs = makeTensor(kIdTimestep, "timestep", QNN_TENSOR_TYPE_APP_WRITE, QNN_DATATYPE_UFIXED_POINT_16,
                                tsDims, &timestepQ, sizeof(timestepQ), &qUnetTimestep);
        auto inLat = makeTensor(kIdUnetLatent, "latent", QNN_TENSOR_TYPE_APP_WRITE, QNN_DATATYPE_UFIXED_POINT_16,
                                 latentDims, latentQ.data(), latentQ.size() * sizeof(uint16_t), &qUnetLatentIn);
        auto inEmb = makeTensor(kIdTextEmb, "text_emb", QNN_TENSOR_TYPE_APP_WRITE, QNN_DATATYPE_UFIXED_POINT_16,
                                 embDims, embQ.data(), embQ.size() * sizeof(uint16_t), &qUnetTextEmbIn);
        auto out = makeTensor(kIdOutputLatent, "output_latent", QNN_TENSOR_TYPE_APP_READ, QNN_DATATYPE_UFIXED_POINT_16,
                               latentDims, outBuf.data(), outBuf.size() * sizeof(uint16_t), &qUnetLatentOut);

        std::vector<Qnn_Tensor_t> ins{inTs, inLat, inEmb};
        std::vector<Qnn_Tensor_t> outs{out};
        if (graphErr.empty()) graphErr = runGraph(session, session->unetGraph, "unet", ins, outs);

        std::vector<float> noise(outBuf.size());
        for (size_t i = 0; i < outBuf.size(); i++) noise[i] = dequantizeU16(outBuf[i], qUnetLatentOut);
        return noise;
    };

    // ---- 4) Loop: UNet 2x por passo (com e sem prompt) + classifier-free guidance ----
    const bool useCfg = guidanceScale > 1.0f;
    for (jint step = 0; step < steps; step++) {
        if (session->cancelRequested) return nullptr;
        double sigma = sigmas[step];
        double t = timesteps[step];

        auto noiseCond = runUnet(latent, sigma, t, condEmbQ);
        std::vector<float> noiseUncond;
        if (useCfg) noiseUncond = runUnet(latent, sigma, t, uncondEmbQ);
        if (!graphErr.empty()) {
            throwJava(env, graphErr);
            return nullptr;
        }

        // Euler (igual ao diffusers): estima x0 a partir da saída do modelo e anda até o próximo sigma.
        const double dt = sigmas[step + 1] - sigma;
        const double s2 = sigma * sigma + 1.0;
        for (size_t i = 0; i < latent.size(); i++) {
            const double pred = useCfg ? noiseUncond[i] + guidanceScale * (noiseCond[i] - noiseUncond[i])
                                       : noiseCond[i];
            const double sample = latent[i];
            const double x0 = vPrediction ? pred * (-sigma / std::sqrt(s2)) + sample / s2
                                          : sample - sigma * pred;
            const double derivative = (sample - x0) / sigma;
            latent[i] = static_cast<float>(sample + derivative * dt);
        }
        env->CallVoidMethod(callback, onStep, step + 1, steps);
        if (env->ExceptionCheck()) return nullptr;
    }
    if (session->cancelRequested) return nullptr;

    // ---- 5) Decode VAE ----
    std::vector<uint16_t> vaeInQ(latent.size());
    for (size_t i = 0; i < latent.size(); i++) vaeInQ[i] = quantizeU16(latent[i] * vaeInputScale, qVaeLatentIn);

    std::vector<uint32_t> latentDims{1, kLatentSide, kLatentSide, kLatentCh};
    std::vector<uint32_t> imgDims{1, kImageSize, kImageSize, 3};
    std::vector<uint16_t> imgOutBuf(static_cast<size_t>(kImageSize) * kImageSize * 3);

    auto vaeIn = makeTensor(kIdVaeLatent, "latent", QNN_TENSOR_TYPE_APP_WRITE, QNN_DATATYPE_UFIXED_POINT_16,
                             latentDims, vaeInQ.data(), vaeInQ.size() * sizeof(uint16_t), &qVaeLatentIn);
    auto vaeOut = makeTensor(kIdImage, "image", QNN_TENSOR_TYPE_APP_READ, QNN_DATATYPE_UFIXED_POINT_16,
                              imgDims, imgOutBuf.data(), imgOutBuf.size() * sizeof(uint16_t), &qVaeImageOut);
    std::vector<Qnn_Tensor_t> vaeIns{vaeIn};
    std::vector<Qnn_Tensor_t> vaeOuts{vaeOut};
    graphErr = runGraph(session, session->vaeGraph, "vae", vaeIns, vaeOuts);
    if (!graphErr.empty()) {
        throwJava(env, graphErr);
        return nullptr;
    }

    // ---- 6) HWC RGB em [0,1] -> ARGB_8888 ----
    std::vector<jint> pixels(static_cast<size_t>(kImageSize) * kImageSize);
    auto to255 = [](float v) {
        return static_cast<uint32_t>(std::lround(std::clamp(v, 0.0f, 1.0f) * 255.0f));
    };
    for (int p = 0; p < kImageSize * kImageSize; p++) {
        uint32_t R = to255(dequantizeU16(imgOutBuf[p * 3 + 0], qVaeImageOut));
        uint32_t G = to255(dequantizeU16(imgOutBuf[p * 3 + 1], qVaeImageOut));
        uint32_t B = to255(dequantizeU16(imgOutBuf[p * 3 + 2], qVaeImageOut));
        pixels[p] = static_cast<jint>(0xFF000000u | (R << 16) | (G << 8) | B);
    }

    jintArray result = env->NewIntArray(static_cast<jsize>(pixels.size()));
    env->SetIntArrayRegion(result, 0, static_cast<jsize>(pixels.size()), pixels.data());
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_dfdx047_lsdelite_ai_1engine_QnnDiffusionEngine_nativeCancel(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* session = reinterpret_cast<QnnSession*>(handle);
    if (session) session->cancelRequested = true;
}

extern "C" JNIEXPORT void JNICALL
Java_com_dfdx047_lsdelite_ai_1engine_QnnDiffusionEngine_nativeRelease(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* session = reinterpret_cast<QnnSession*>(handle);
    if (!session) return;
    auto& registry = sessionRegistry();
    registry.erase(std::remove(registry.begin(), registry.end(), session), registry.end());
    destroySession(session);
}
