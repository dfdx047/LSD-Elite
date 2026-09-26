#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# LSD Elite — instala o motor real MLC LLM (Qwen 2.5 Chat + Coder na GPU
# Adreno via OpenCL) dentro do projeto.
#
# Roda no SEU computador (Linux/macOS), FORA do Android Studio, com:
#   - Android NDK já instalado (ex.: via SDK Manager do Android Studio)
#   - Android Studio instalado (usamos o JBR dele pro passo de empacotamento)
#   - Rust (rustup) — instalado automaticamente por este script se faltar
#   - python3 + pip, git, cmake
#
# Uso:
#   chmod +x scripts/setup-mlc.sh
#   ./scripts/setup-mlc.sh /caminho/do/Android/Sdk/ndk/<versão>
#
# Ao final, o módulo `mlc4j` estará dentro do projeto e `settings.gradle.kts`
# já incluído. Só falta:  ./gradlew assembleDebug -Plsd.mlc=true
# ---------------------------------------------------------------------------
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${MLC_WORK_DIR:-$HOME/.cache/lsdelite-mlc-build}"
NDK_PATH="${1:-${ANDROID_NDK:-}}"

if [[ -z "$NDK_PATH" || ! -d "$NDK_PATH" ]]; then
  echo "Uso: $0 /caminho/do/Android/Sdk/ndk/<versão>"
  echo "(ou exporte ANDROID_NDK antes de rodar)"
  exit 1
fi

# 0) JBR do Android Studio — o pipeline de empacotamento do mlc_llm precisa de
#    um JDK aqui (independente do JDK 17 que você já configurou pro Gradle em
#    ~/.gradle/gradle.properties — isso NÃO mexe naquela configuração, só vale
#    dentro deste script).
if [[ -z "${JAVA_HOME:-}" || ! -d "${JAVA_HOME:-/nonexistent}" ]]; then
  for candidate in /opt/android-studio/jbr /usr/local/android-studio/jbr "$HOME/android-studio/jbr"; do
    if [[ -d "$candidate" ]]; then
      export JAVA_HOME="$candidate"
      break
    fi
  done
fi
if [[ -z "${JAVA_HOME:-}" || ! -d "$JAVA_HOME" ]]; then
  echo "!! Não achei o JBR do Android Studio automaticamente."
  echo "   Roda: find / -maxdepth 6 -iname jbr -type d 2>/dev/null"
  echo "   E depois: export JAVA_HOME=/caminho/achado && ./scripts/setup-mlc.sh ..."
  exit 1
fi
echo "== JAVA_HOME: $JAVA_HOME"

# 0.5) git-lfs — o download dos pesos (HF://...) usa Git LFS por baixo.
if ! command -v git-lfs >/dev/null 2>&1; then
  echo "!! git-lfs não encontrado. Instale com o gerenciador de pacotes da sua"
  echo "   distro, por exemplo:"
  echo "     sudo apt install git-lfs      (Debian/Ubuntu)"
  echo "     sudo dnf install git-lfs      (Fedora)"
  echo "     sudo pacman -S git-lfs        (Arch)"
  echo "   depois rode: git lfs install"
  echo "   e execute este script de novo."
  exit 1
fi
git lfs install --skip-repo >/dev/null 2>&1 || true

# 1) Rust — mlc_llm precisa pra compilar parte do tokenizer/runtime
if ! command -v cargo >/dev/null 2>&1; then
  echo "\n== Instalando Rust (rustup)..."
  curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh -s -- -y
fi
source "$HOME/.cargo/env"

echo "== Projeto: $PROJECT_DIR"
echo "== NDK:     $NDK_PATH"
echo "== Build:   $WORK_DIR"

mkdir -p "$WORK_DIR"
cd "$WORK_DIR"

# 2) Clonar o MLC-LLM (se ainda não tiver)
if [[ ! -d mlc-llm ]]; then
  echo "\n== Clonando mlc-ai/mlc-llm..."
  git clone --recursive https://github.com/mlc-ai/mlc-llm.git
else
  echo "\n== mlc-llm já clonado, atualizando..."
  (cd mlc-llm && git pull && git submodule update --init --recursive)
fi

MLC_LLM_SOURCE_DIR="$WORK_DIR/mlc-llm"
export MLC_LLM_SOURCE_DIR
export TVM_SOURCE_DIR="$MLC_LLM_SOURCE_DIR/3rdparty/tvm"

# 3) Ambiente Python isolado — usa uma versão testada (3.11/3.12/3.13) em vez do
#    python3 do sistema, que em distros rolling release (Arch/CachyOS) costuma já
#    estar em versão nova demais (3.14+) e causa segfaults nos wheels pré-compilados
#    do TVM/mlc_llm.
PY_BIN=""
for candidate in python3.12 python3.13 python3.11; do
  if command -v "$candidate" >/dev/null 2>&1; then
    PY_BIN="$candidate"
    break
  fi
done
if [[ -z "$PY_BIN" ]]; then
  # Procura instalações feitas via pyenv (~/.pyenv/versions/3.12.x/bin/python3.12)
  PY_BIN=$(ls "$HOME"/.pyenv/versions/3.12*/bin/python3.12 2>/dev/null | sort -V | tail -1)
  PY_BIN="${PY_BIN:-$(ls "$HOME"/.pyenv/versions/3.13*/bin/python3.13 2>/dev/null | sort -V | tail -1)}"
fi
if [[ -z "$PY_BIN" ]]; then
  echo "!! Não achei Python 3.11/3.12/3.13 instalado (só o do sistema, que pode ser"
  echo "   novo demais e causar segfault no compilador do TVM). Instale com pyenv:"
  echo "     curl -fsSL https://pyenv.run | bash"
  echo "     ~/.pyenv/bin/pyenv install 3.12.8"
  echo "   e execute este script de novo."
  exit 1
fi
echo "== Python: $($PY_BIN --version) ($PY_BIN)"

if [[ -d .venv ]] && ! .venv/bin/python --version 2>&1 | grep -qE "3\.(11|12|13)\."; then
  echo "== venv existente está com uma versão de Python errada, recriando..."
  rm -rf .venv
fi
if [[ ! -d .venv ]]; then
  echo "\n== Criando venv..."
  "$PY_BIN" -m venv .venv
fi
source .venv/bin/activate

echo "\n== Instalando mlc-ai / mlc-llm (variante cpu — é o toolchain que roda"
echo "   no seu PC pra cross-compilar pro Android; não tem relação com a regra de"
echo "   NPU/GPU do app, que é sobre o que roda DENTRO do celular)..."
pip install -U pip
# Usa o canal ESTÁVEL (versão fixa 0.20.0), não o nightly: o nightly mais recente
# tem uma regressão conhecida que causa segfault do TVM em "Dlight low-level
# optimizations" ao empacotar pro Android. Remove qualquer nightly instalado antes
# (nomes de pacote diferentes, mas colidem no mesmo módulo Python).
pip uninstall -y mlc-ai-nightly-cpu mlc-llm-nightly-cpu >/dev/null 2>&1 || true
pip install --pre -U -f https://mlc.ai/wheels mlc-ai-cpu mlc-llm-cpu
# Dependências que o pacote não declara mas o CLI usa em runtime.
pip install -U psutil

# 4) Variáveis de ambiente que o mlc_llm precisa pra cross-compilar pro Android
export ANDROID_NDK="$NDK_PATH"
export TVM_NDK_CC="$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang"
if [[ ! -x "$TVM_NDK_CC" ]]; then
  # macOS usa outro prefixo de toolchain
  export TVM_NDK_CC="$ANDROID_NDK/toolchains/llvm/prebuilt/darwin-x86_64/bin/aarch64-linux-android24-clang"
fi
if [[ ! -x "$TVM_NDK_CC" ]]; then
  echo "!! Não encontrei o clang do NDK em $ANDROID_NDK. Confira a versão do NDK."
  echo "   (a documentação oficial do mlc-llm recomenda NDK 27.x; se a versão"
  echo "   que você tem der problema mais na frente, tenta outra instalada em"
  echo "   ~/Android/Sdk/ndk/)"
  exit 1
fi

# 5) Diretório de empacotamento — com o mlc-package-config.json dos modelos.
#    Os model_id têm que bater com os usados pelo ModelRepository.kt do app
#    (Qwen 2.5 Chat e Coder, quantização q4f16_1).
PACKAGE_DIR="$WORK_DIR/package"
mkdir -p "$PACKAGE_DIR"
cat > "$PACKAGE_DIR/mlc-package-config.json" <<'EOF'
{
  "device": "android",
  "model_list": [
    {
      "model": "HF://mlc-ai/Qwen2.5-7B-Instruct-q4f16_1-MLC",
      "model_id": "Qwen2.5-7B-Instruct-q4f16_1-MLC",
      "estimated_vram_bytes": 4500000000
    },
    {
      "model": "HF://mlc-ai/Qwen2.5-Coder-7B-Instruct-q4f16_1-MLC",
      "model_id": "Qwen2.5-Coder-7B-Instruct-q4f16_1-MLC",
      "estimated_vram_bytes": 4500000000
    }
  ]
}
EOF

echo "\n== Empacotando (mlc_llm package)... isso demora bastante (baixa modelos, compila o runtime)."
cd "$PACKAGE_DIR"
rm -rf dist
if command -v mlc_llm >/dev/null 2>&1; then
  mlc_llm package
else
  # Em algumas versões o pip não registra o script de console "mlc_llm" no
  # PATH da venv — o módulo Python sempre funciona do mesmo jeito.
  python -m mlc_llm package
fi

# 6) Plugar no projeto LSD Elite
echo "\n== Copiando mlc4j para o projeto..."
rm -rf "$PROJECT_DIR/mlc4j"
cp -r dist/mlc4j "$PROJECT_DIR/mlc4j"

SETTINGS="$PROJECT_DIR/settings.gradle.kts"
if ! grep -q '":mlc4j"' "$SETTINGS" 2>/dev/null; then
  echo 'include(":mlc4j")' >> "$SETTINGS"
  echo "== Adicionado include(\":mlc4j\") em settings.gradle.kts"
fi

echo "\n== Pronto. Agora rode, dentro de $PROJECT_DIR:"
echo "   ./gradlew assembleDebug -Plsd.mlc=true"
echo ""
echo "Dica: pra não digitar -Plsd.mlc=true toda vez, adicione ao"
echo "gradle.properties do projeto: lsd.mlc=true"
