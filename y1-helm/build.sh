#!/bin/bash

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_SDK_PATH:-$HOME/android-sdk}"
GRADLE_DIR="$SCRIPT_DIR/build-env/gradle87"
GRADLE_BIN="$GRADLE_DIR/gradle-8.7/bin/gradle"

if [ ! -x "$GRADLE_BIN" ]; then
    echo "Downloading Gradle 8.7..."
    mkdir -p "$GRADLE_DIR"
    wget -q https://services.gradle.org/distributions/gradle-8.7-bin.zip -O "$GRADLE_DIR/gradle-8.7-bin.zip"
    unzip -q "$GRADLE_DIR/gradle-8.7-bin.zip" -d "$GRADLE_DIR"
    rm "$GRADLE_DIR/gradle-8.7-bin.zip"
fi

export ANDROID_HOME="$SDK_DIR"
export PATH="$GRADLE_DIR/gradle-8.7/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

cd "$SCRIPT_DIR"

echo "Building Y1 Helm..."
"$GRADLE_BIN" assembleDebug

APK="$SCRIPT_DIR/app/build/outputs/apk/debug/app-debug.apk"

if [ -f "$APK" ]; then
    echo "Signing APK with platform keys..."
    $ANDROID_HOME/build-tools/34.0.0/apksigner sign \
        --ks "$SCRIPT_DIR/keys/platform.jks" \
        --ks-key-alias platform \
        --ks-pass pass:android \
        --key-pass pass:android \
        "$APK"
    echo "Signed."
fi

echo ""
echo "Build complete: $APK"
