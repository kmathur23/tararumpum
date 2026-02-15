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
if [[ -n "${STREAMLIT_BASE_URL:-}" ]]; then
  GRADLE_ARGS+=("-PSTREAMLIT_BASE_URL=$STREAMLIT_BASE_URL")
fi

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
