# Выпуск релиза

Версия 1.0.3, `versionCode = 4`. Каждый следующий релиз — `versionCode + 1`
и `versionName` по схеме `X.Y.Z`.

Распространение: исходники и релизные APK — на GitHub, дистрибуция — F-Droid
(официальный индекс). Магазины RuStore/Google Play не используются.

## Ключ подписи

| | |
|---|---|
| Файл ключа | `keys/tunnelbroker-release.jks` в корне проекта (исключён `.gitignore`) |
| Alias | `tunnelbroker` |
| Пароли и путь | `keystore.properties` в корне проекта (в `.gitignore`) |
| Отпечаток SHA-256 | `05:B3:03:2D:D9:C9:6D:EB:8B:E2:22:E6:BF:43:CC:5A:62:25:34:E9:EA:E0:6A:5C:AA:CA:45:03:DD:7A:80:CB` |
| Годен до | 2054-03-22 (10 000 дней) |

**Потеря ключа = невозможность обновить приложение по GitHub-каналу.** Сделай
резервную копию `.jks` и `keystore.properties` минимум в двух местах
(флешка + менеджер паролей). В репозиторий не коммитить: `.gitignore` их исключает.

Ключ F-Droid — отдельный. F-Droid собирает приложение из исходников и подписывает
своим ключом; на ключ проекта он не претендует и в секреты его не просит.

## Локальная сборка

```bash
./scripts/release.sh
```

Скрипт собирает `assembleRelease` (R8 + shrinkResources), проверяет подпись через
`apksigner` и кладёт файл в `dist/tunnelbroker-<версия>.apk`, печатая размер, sha256
и отпечаток ключа. Без `keystore.properties` APK останется неподписанным, и скрипт
на этом упадёт.

## GitHub: релиз из тега

Релиз собирает CI, ключ подписи приходит из секретов репозитория — локальная машина
в процессе не участвует.

1. Поднять версию в `app/build.gradle.kts` (`versionCode + 1`, новый `versionName`).
2. Добавить changelog `fastlane/metadata/android/ru-RU/changelogs/<versionCode>.txt`
   (и `en-US/`), закоммитить.
3. Поставить тег и запушить:

```bash
git tag -a v1.0.4 -m "TunnelBroker 1.0.4"
git push origin main --follow-tags
```

Workflow `.github/workflows/release.yml` проверит, что тег совпадает с `versionName`,
прогонит юнит-тесты, соберёт и подпишет APK, проверит подпись `apksigner` и
прикрепит к релизу APK и `SHA256SUMS.txt`.

Один раз нужно завести секреты (Settings → Secrets and variables → Actions):

| Секрет | Значение |
|---|---|
| `ANDROID_KEYSTORE_B64` | `base64 -w0 keys/tunnelbroker-release.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | `storePassword` из `keystore.properties` |
| `ANDROID_KEY_ALIAS` | `keyAlias`, то есть `tunnelbroker` |
| `ANDROID_KEY_PASSWORD` | `keyPassword` из `keystore.properties` |

Компрометация аккаунта GitHub = компрометация ключа подписи. Включите 2FA и
fine-grained токены; при подозрении на утечку ключ придётся менять, а приложение —
перевыпускать под новым (обновление поверх старого станет невозможным).

Запасной путь без CI — `scripts/release.sh` плюс ручная загрузка APK в релиз.

## F-Droid

Приёмка идёт через Merge Request в `gitlab.com/fdroid/fdroiddata`; срок — недели,
иногда месяцы. Метаданные — `fdroiddata/com.tunnelbroker.yml` в этом репозитории
(копия для MR, не рабочий файл индекса).

Порядок:

1. Убедиться, что сборка без `keystore.properties` даёт
   `app/build/outputs/apk/release/app-release-unsigned.apk` — из неё F-Droid
   собирает и подписывает сам.
2. Форк `fdroiddata`, файл `metadata/com.tunnelbroker.yml`, затем
   `fdroid lint com.tunnelbroker` и `fdroid rewritemeta com.tunnelbroker`.
3. MR с описанием приложения. Тексты берутся из
   `fastlane/metadata/android/` (F-Droid читает их из основного репозитория).

`AutoUpdateMode: Version` + `UpdateCheckMode: Tags`: после приёмки F-Droid сам
подхватывает новые теги `v*`.

### Подписи разных каналов

GitHub-APK подписан ключом проекта, F-Droid — своим. Это два разных приложения
с точки зрения Android: перейти с одного на другой можно только переустановкой,
настройки при этом теряются. Чтобы подпись совпадала, нужны воспроизводимые сборки
(`Binaries:` в метаданных): F-Droid проверяет, что его сборка совпадает с
приложенным APK, и раздаёт APK проекта. Это отдельная задача, не блокирующая
первую публикацию.

### Промежуточный канал

Пока MR не принят, обновления можно раздавать через IzzyOnDroid
(`gitlab.com/IzzyOnDroid/repo`) или через собственный репозиторий на GitHub Pages:
`fdroid` собирает `index-v2.json` из `dist/`, клиент F-Droid подключает его по URL
и обновляется без участия индекса.

### Особенности этого репозитория

Репозиторий на GitHub создан в формате **SHA-256** (новая политика GitHub для
новых репозиториев). Это влияет на две вещи:

- `actions/checkout` нужен **v6+**: v4 инициализирует git как sha1 и падает
  с `mismatched algorithms: client sha1; server sha256`.
- Клонирование требует git ≥ 2.29. Сборочный сервер F-Droid на Debian trixie
  проходит, а вот старые локальные клоны могут не справиться.

Сборка многомодульная (`:app`), поэтому в метаданных F-Droid обязателен
`output:`: без него F-Droid ищет APK в `<корень>/build/outputs/apk/release`,
а он лежит в `app/build/outputs/apk/release`.

`compileSdk = 37` — самая свежая платформа. Сборочный сервер F-Droid
предустанавливает до android-33 и разрешает Gradle доставлять остальное,
но если приёмка упрётся именно в SDK, вариант — снизить `compileSdk`
до платформы, которую сервер уже держит.
