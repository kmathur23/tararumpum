#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ANDROID_DIR="$ROOT_DIR/mobile_app/android"
DIST_DIR="$ROOT_DIR/mobile_app/dist"
DEFAULT_SDK="$HOME/Library/Android/sdk"
SDK_DIR="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$DEFAULT_SDK}}"

if [[ -x "/opt/homebrew/opt/openjdk@17/bin/java" ]]; then
  export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
  export PATH="/opt/homebrew/opt/openjdk@17/bin:$PATH"
elif [[ -x "/opt/homebrew/opt/openjdk/bin/java" ]]; then
  export JAVA_HOME="/opt/homebrew/opt/openjdk"
  export PATH="/opt/homebrew/opt/openjdk/bin:$PATH"
fi

if ! command -v java >/dev/null 2>&1; then
  echo "Java runtime not found. Install JDK 17+ first."
  exit 1
fi

if ! java -version >/dev/null 2>&1; then
  echo "Java command is present but runtime is not configured correctly."
  echo "Install JDK 17+ and ensure 'java -version' works."
  exit 1
fi

if [[ ! -d "$SDK_DIR" ]]; then
  echo "Android SDK not found at: $SDK_DIR"
  echo "Set ANDROID_SDK_ROOT or install Android SDK."
  exit 1
fi

export ANDROID_SDK_ROOT="$SDK_DIR"
export ANDROID_HOME="$SDK_DIR"

GRADLE_ARGS=()
[[ -n "${NOMINATIM_URL:-}" ]] && GRADLE_ARGS+=("-PNOMINATIM_URL=$NOMINATIM_URL")
[[ -n "${OSRM_URL:-}" ]] && GRADLE_ARGS+=("-POSRM_URL=$OSRM_URL")
[[ -n "${OVERPASS_ENDPOINTS:-}" ]] && GRADLE_ARGS+=("-POVERPASS_ENDPOINTS=$OVERPASS_ENDPOINTS")
[[ -n "${OLLAMA_URL:-}" ]] && GRADLE_ARGS+=("-POLLAMA_URL=$OLLAMA_URL")
[[ -n "${LOCAL_LLM_MODEL:-}" ]] && GRADLE_ARGS+=("-PLOCAL_LLM_MODEL=$LOCAL_LLM_MODEL")
[[ -n "${LOCAL_LORA_MODEL:-}" ]] && GRADLE_ARGS+=("-PLOCAL_LORA_MODEL=$LOCAL_LORA_MODEL")
[[ -n "${LOCAL_LLAMACPP_BIN:-}" ]] && GRADLE_ARGS+=("-PLOCAL_LLAMACPP_BIN=$LOCAL_LLAMACPP_BIN")
[[ -n "${LOCAL_LLAMACPP_GPU_LAYERS:-}" ]] && GRADLE_ARGS+=("-PLOCAL_LLAMACPP_GPU_LAYERS=$LOCAL_LLAMACPP_GPU_LAYERS")
[[ -n "${LOCAL_LLAMACPP_THREADS:-}" ]] && GRADLE_ARGS+=("-PLOCAL_LLAMACPP_THREADS=$LOCAL_LLAMACPP_THREADS")
[[ -n "${OLLAMA_NUM_CTX:-}" ]] && GRADLE_ARGS+=("-POLLAMA_NUM_CTX=$OLLAMA_NUM_CTX")
[[ -n "${OLLAMA_NUM_KEEP:-}" ]] && GRADLE_ARGS+=("-POLLAMA_NUM_KEEP=$OLLAMA_NUM_KEEP")
[[ -n "${ONDEVICE_MODEL_URL:-}" ]] && GRADLE_ARGS+=("-PONDEVICE_MODEL_URL=$ONDEVICE_MODEL_URL")
[[ -n "${ONDEVICE_MODEL_FILE:-}" ]] && GRADLE_ARGS+=("-PONDEVICE_MODEL_FILE=$ONDEVICE_MODEL_FILE")
[[ -n "${FASTAPI_BASE_URL:-}" ]] && GRADLE_ARGS+=("-PFASTAPI_BASE_URL=$FASTAPI_BASE_URL")
[[ -n "${IN_MEMORY_DB:-}" ]] && GRADLE_ARGS+=("-PIN_MEMORY_DB=$IN_MEMORY_DB")

(
  cd "$ANDROID_DIR"
  if (( ${#GRADLE_ARGS[@]} > 0 )); then
    ./gradlew clean app:assembleRelease app:bundleRelease "${GRADLE_ARGS[@]}"
  else
    ./gradlew clean app:assembleRelease app:bundleRelease
  fi
)

mkdir -p "$DIST_DIR"
STAMP="$(date +%Y%m%d_%H%M%S)"

APK_UNSIGNED="$ANDROID_DIR/app/build/outputs/apk/release/app-release-unsigned.apk"
APK_SIGNED="$ANDROID_DIR/app/build/outputs/apk/release/app-release.apk"
AAB_PATH="$ANDROID_DIR/app/build/outputs/bundle/release/app-release.aab"
APKSIGNER="$SDK_DIR/build-tools/34.0.0/apksigner"
DEBUG_KEYSTORE="$HOME/.android/debug.keystore"
SIGNED_DEBUG_OUT="$DIST_DIR/tararumpum-release-debugsigned-$STAMP.apk"

if [[ -f "$APK_SIGNED" ]]; then
  cp "$APK_SIGNED" "$DIST_DIR/tararumpum-release-$STAMP.apk"
elif [[ -f "$APK_UNSIGNED" ]]; then
  cp "$APK_UNSIGNED" "$DIST_DIR/tararumpum-release-unsigned-$STAMP.apk"
  if [[ -x "$APKSIGNER" && -f "$DEBUG_KEYSTORE" ]]; then
    "$APKSIGNER" sign \
      --ks "$DEBUG_KEYSTORE" \
      --ks-key-alias androiddebugkey \
      --ks-pass pass:android \
      --key-pass pass:android \
      --v4-signing-enabled false \
      --out "$SIGNED_DEBUG_OUT" \
      "$APK_UNSIGNED"
    "$APKSIGNER" verify --verbose "$SIGNED_DEBUG_OUT" >/dev/null
  fi
else
  echo "Release APK not found."
  exit 1
fi

if [[ -f "$AAB_PATH" ]]; then
  cp "$AAB_PATH" "$DIST_DIR/tararumpum-release-$STAMP.aab"
else
  echo "Release AAB not found."
  exit 1
fi

echo "Deployment artifacts generated in: $DIST_DIR"
ls -lh "$DIST_DIR" | tail -n +2
