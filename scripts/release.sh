#!/usr/bin/env bash
# Собирает подписанный релизный APK в dist/ и проверяет подпись.
# Требует keystore.properties в корне (см. docs/release.md).
set -euo pipefail
cd "$(dirname "$0")/.."

export JAVA_HOME="${JAVA_HOME:-/opt/android-studio/jbr}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"

[ -f keystore.properties ] || { echo "Нет keystore.properties — читай docs/release.md" >&2; exit 1; }

./gradlew --quiet :app:assembleRelease

APK=$(ls -t app/build/outputs/apk/release/*.apk | head -1)
NAME=tunnelbroker-$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts).apk

APKSIGNER=$(ls -d "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
"$APKSIGNER" verify --print-certs "$APK" >/dev/null || { echo "APK не подписан: $APK" >&2; exit 1; }

mkdir -p dist
cp "$APK" "dist/$NAME"
echo "APK:      dist/$NAME"
echo "размер:   $(du -h "dist/$NAME" | cut -f1)"
echo "версия:   $(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts) ($(sed -n 's/.*versionCode = \(.*\)/\1/p' app/build.gradle.kts))"
echo "sha256:   $(sha256sum "dist/$NAME" | cut -d' ' -f1)"
echo "отпечаток: $("$APKSIGNER" verify --print-certs "$APK" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)"