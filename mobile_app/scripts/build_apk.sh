#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ANDROID_DIR="$ROOT_DIR/mobile_app/android"
DEFAULT_SDK="$HOME/Library/Android/sdk"
SDK_DIR="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$DEFAULT_SDK}}"

# Prefer Homebrew JDK if available.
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

run_gradle_assemble() {
  if (( ${#GRADLE_ARGS[@]} > 0 )); then
    ./gradlew assembleDebug "${GRADLE_ARGS[@]}"
  else
    ./gradlew assembleDebug
  fi
}

if [[ -x "$ANDROID_DIR/gradlew" ]]; then
  (
    cd "$ANDROID_DIR"
    run_gradle_assemble
  )
elif command -v gradle >/dev/null 2>&1; then
  (
    cd "$ANDROID_DIR"
    gradle wrapper --gradle-version 8.7
    run_gradle_assemble
  )
else
  echo "Gradle wrapper missing and 'gradle' command not found."
  echo "Open mobile_app/android in Android Studio once to generate wrapper, then rerun."
  exit 1
fi

APK_PATH="$ANDROID_DIR/app/build/outputs/apk/debug/app-debug.apk"
if [[ -f "$APK_PATH" ]]; then
  echo "APK generated: $APK_PATH"
else
  echo "Build finished but APK not found at expected path: $APK_PATH"
  exit 1
fi
