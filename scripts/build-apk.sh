#!/bin/sh
set -eu
PROJECT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
export JAVA_HOME="${JAVA_HOME:-/Volumes/Mac Mini 1tb Ext/Projects/Dev-Tools/jdk17}"
export ANDROID_HOME="${ANDROID_HOME:-/Volumes/Mac Mini 1tb Ext/Projects/Dev-Tools/android-sdk}"
export GRADLE_USER_HOME="$PROJECT_DIR/.build-tools/gradle-user-home"
export TMPDIR="$PROJECT_DIR/.build-tools/tmp"
export PATH="$JAVA_HOME/bin:$PATH"
mkdir -p "$TMPDIR" "$PROJECT_DIR/dist"
cd "$PROJECT_DIR"
if [ ! -f .build-tools/debug.keystore ]; then
 keytool -genkeypair -keystore .build-tools/debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Z Adhaan Debug,O=ZSK,C=CA'
fi
./gradlew :app:assembleDebug "$@"
cp app/build/outputs/apk/debug/app-debug.apk dist/z-adhaan-debug.apk
shasum -a 256 dist/z-adhaan-debug.apk
