#!/usr/bin/env bash
# Публикует dist/tunnelbroker-<версия>.apk в GitHub Releases напрямую, без CI.
# Запасной путь, когда workflow .github/workflows/release.yml недоступен.
#
# Нужны: GITHUB_TOKEN (fine-grained, Contents: Read and write) и GITHUB_REPO.
# Токен можно не экспортировать, а положить в .secrets/gh_token (в .gitignore).
set -euo pipefail
cd "$(dirname "$0")/.."

[ -n "${GITHUB_TOKEN:-}" ] || GITHUB_TOKEN=$(tr -d '\r\n' < .secrets/gh_token 2>/dev/null || true)
: "${GITHUB_TOKEN:?нужен GITHUB_TOKEN или файл .secrets/gh_token}"
GITHUB_REPO="${GITHUB_REPO:-CaesarRulezzz/TunnelBroker}"

VER=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
APK=dist/tunnelbroker-$VER.apk
[ -f "$APK" ] || { echo "Нет $APK — сначала scripts/release.sh" >&2; exit 1; }

api="https://api.github.com/repos/$GITHUB_REPO"
auth=(-H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json")

# Релиз мог уже создать CI по тегу — тогда доливаем APK в него, а не падаем.
if curl -sf "${auth[@]}" "$api/releases/tags/v$VER" > /dev/null; then
  echo "Релиз v$VER уже есть, добавляю APK…"
  id=$(curl -sf "${auth[@]}" "$api/releases/tags/v$VER" | sed -n 's/.*"id":[ ]*\([0-9]*\).*/\1/p' | head -1)
else
  release=$(curl -sf "${auth[@]}" -X POST "$api/releases" \
    -d "{\"tag_name\":\"v$VER\",\"name\":\"$VER\",\"body\":\"TunnelBroker $VER\"}") \
    || { echo "Не удалось создать релиз v$VER" >&2; exit 1; }
  id=$(printf '%s' "$release" | sed -n 's/.*"id":[ ]*\([0-9]*\).*/\1/p' | head -1)
  echo "Релиз v$VER создан (id $id)"
fi

curl -sf "${auth[@]}" -X POST \
  -H "Content-Type: application/vnd.android.package-archive" \
  --data-binary "@$APK" \
  "https://uploads.github.com/repos/$GITHUB_REPO/releases/$id/assets?name=$(basename "$APK")" \
  >/dev/null
echo "Готово: https://github.com/$GITHUB_REPO/releases/tag/v$VER"
