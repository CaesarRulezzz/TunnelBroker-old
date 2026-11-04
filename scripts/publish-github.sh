#!/usr/bin/env bash
# Публикует dist/tunnelbroker-<версия>.apk в GitHub Releases.
# Нужны переменные окружения: GITHUB_TOKEN (PAT со scope repo) и GITHUB_REPO (owner/name).
set -euo pipefail
cd "$(dirname "$0")/.."

: "${GITHUB_TOKEN:?нужен GITHUB_TOKEN}"
: "${GITHUB_REPO:?нужен GITHUB_REPO, например drako/TunnelBroker}"

VER=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
APK=dist/tunnelbroker-$VER.apk
[ -f "$APK" ] || { echo "Нет $APK — сначала scripts/release.sh" >&2; exit 1; }

api="https://api.github.com/repos/$GITHUB_REPO"
auth=(-H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json")

release=$(curl -sf "${auth[@]}" -X POST "$api/releases" \
  -d "{\"tag_name\":\"v$VER\",\"name\":\"$VER\",\"body\":\"TunnelBroker $VER\"}") \
  || { echo "Не удалось создать релиз v$VER (репозиторий есть? тег занят?)" >&2; exit 1; }

id=$(printf '%s' "$release" | sed -n 's/.*"id":[ ]*\([0-9]*\).*/\1/p' | head -1)
echo "Релиз v$VER создан (id $id), загружаю APK…"

curl -sf "${auth[@]}" -X POST \
  -H "Content-Type: application/vnd.android.package-archive" \
  --data-binary "@$APK" \
  "https://uploads.github.com/repos/$GITHUB_REPO/releases/$id/assets?name=$(basename "$APK")" \
  >/dev/null
echo "Готово: https://github.com/$GITHUB_REPO/releases/tag/v$VER"