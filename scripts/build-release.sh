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
if [ ! -s keystore.properties ]; then
    echo 'Missing keystore.properties. See README.md for independent release signing setup.' >&2
    exit 1
fi
./gradlew :app:assembleRelease "$@"
cp app/build/outputs/apk/release/app-release.apk dist/z-adhaan-0.1.1.apk
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose dist/z-adhaan-0.1.1.apk
shasum -a 256 dist/z-adhaan-0.1.1.apk > dist/SHA256SUMS.txt
cat dist/SHA256SUMS.txt
