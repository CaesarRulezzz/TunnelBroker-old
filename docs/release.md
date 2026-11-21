# Выпуск релиза

Версия 1.0.2, `versionCode = 3` (1.0.1 с `versionCode = 2` — в дистрибутиве). Каждый следующий релиз — `versionCode + 1`.

## Ключ подписи

| | |
|---|---|
| Файл ключа | `keys/tunnelbroker-release.jks` в корне проекта (исключён `.gitignore`, в git не едет) |
| Alias | `tunnelbroker` |
| Пароли и путь | `keystore.properties` в корне проекта (в `.gitignore`) |
| Отпечаток SHA-256 | `05:B3:03:2D:D9:C9:6D:EB:8B:E2:22:E6:BF:43:CC:5A:62:25:34:E9:EA:E0:6A:5C:AA:CA:45:03:DD:7A:80:CB` |
| Годен до | 2054-03-22 (10 000 дней) |

**Потеря ключа = невозможность обновить приложение в обоих магазинах.** Сделай резервную копию
`.jks` и `keystore.properties` минимум в двух местах (флешка + менеджер паролей). В репозиторий
не коммитить: `.gitignore` их уже исключает.

## Сборка

```bash
./scripts/release.sh
```

Скрипт собирает `assembleRelease` (R8 + shrinkResources), проверяет подпись через `apksigner` и
кладёт файл в `dist/tunnelbroker-<версия>.apk`, печатая размер, sha256 и отпечаток ключа.
Без `keystore.properties` APK останется неподписанным, и скрипт на этом упадёт.

## GitHub

Что нужно один раз: аккаунт GitHub, публичный репозиторий и PAT (classic, scope `repo`).

```bash
GITHUB_TOKEN=... GITHUB_REPO=drako/TunnelBroker ./scripts/publish-github.sh
```

Скрипт создаёт релиз `v<версия>` и прикрепляет APK. Страница проекта — `README.md`;
политика конфиденциальности (`docs/store/`), если понадобится публичная ссылка, раздаётся
через GitHub Pages из папки `docs/`: Settings → Pages → Source: `main`, `/docs`.

## RuStore

Порядок важен, потому что **API публикует только обновления**: метод создания черновика
требует, чтобы у приложения уже была хотя бы одна активная версия в консоли. Первая версия
загружается вручную через [консоль RuStore](https://console.rustore.ru).

Что нужно:

1. Аккаунт разработчика (самозанятый / ИП / юрлицо), приложение создаётся в консоли.
2. Карточка: название и описания — `docs/store/listing.md`, иконка `docs/store/icon-512.png`
   (512×512, PNG ≤ 3 МБ), скриншоты — `docs/screenshots/ru` и `en` (1080×1920).
3. Ссылка на политику конфиденциальности — `docs/store/privacy.md` (нужен публичный URL,
   см. GitHub Pages выше; в тексте осталась заглушка «укажите контактный адрес»).
4. Декларация разрешений: приложение просит `INTERNET`, `ACCESS_NETWORK_STATE`,
   `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`,
   `RECEIVE_BOOT_COMPLETED`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` —
   чувствительные описываются в консоли при первой загрузке.
5. Для API-обновлений: в консоли «Компания → API RuStore» создать ключ (выбрать приложение
   и методы загрузки/публикации), сохранить приватный ключ; понадобится `keyId`.
   Авторизация: `POST https://public-api-m.rustore.ru/public/auth/` с `signature` =
   SHA512withRSA от `keyId + timestamp`.

Модерация RuStore смотрит на VPN/прокси-приложения внимательно. В описании явно сказано, что
своих прокси у приложения нет — пользователь подключает свои; это главный аргумент при вопросе
модератора.