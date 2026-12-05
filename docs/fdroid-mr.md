# Merge request: add com.tunnelbroker

Файл для MR: `metadata/com.tunnelbroker.yml` — копия
[fdroiddata/com.tunnelbroker.yml](../fdroiddata/com.tunnelbroker.yml)
из основного репозитория.

Проверено локально `fdroid lint com.tunnelbroker` (без замечаний) и приведено
к канону через `fdroid rewritemeta com.tunnelbroker`.

---

## Текст Merge Request

**Заголовок:**

```
New app: TunnelBroker (com.tunnelbroker)
```

**Описание:**

```markdown
Adds TunnelBroker, a local SOCKS5 proxy for Android with automatic failover
between the user's own upstream proxies.

Closes #(номер issue, если есть — иначе строку убрать)

### What the app does

Runs a SOCKS5 server on 127.0.0.1 and forwards connections to external SOCKS5
proxies supplied by the user. When the primary proxy fails, traffic moves to
the backup; when it recovers, traffic returns after a debounce.

### Why it is not a VPN or a proxy provider

This is the point moderators usually ask about first, so stating it up front:
the app ships no servers, no subscriptions and no bundled endpoints. The user
configures their own SOCKS5 servers. It does not create a VPN interface and
does not take the network away from the system — only apps the user points at
the proxy see the tunnel.

### Anti-features

None. No ads, no analytics, no trackers, no network calls except the user's own
proxies and a connectivity check page fetched *through* those proxies.

### Metadata

- Descriptions, screenshots and changelog live in `fastlane/metadata/android/`
  in the upstream repository (`ru-RU` and `en-US`).
- `AutoUpdateMode: Version` with `UpdateCheckMode: Tags` — releases are tagged
  `v<versionName>` and built by GitHub Actions.
- The build has no proprietary dependencies and no prebuilt binaries. Release
  signing is the only thing that needs a secret, and F-Droid builds and signs
  the app itself, so `assembleRelease` runs unsigned without any keystore.

### Build notes

- Multi-module Gradle project, so `output:` is required; without it F-Droid
  looks for the APK in the repo root instead of `app/build/outputs/apk/release`.
- `compileSdk = 37`. The buildserver preinstalls platforms up to android-33 and
  lets Gradle fetch newer ones; if that fails on the buildserver, please say so
  and I will lower the compileSdk.

### Upstream

- Source: https://github.com/CaesarRulezzz/TunnelBroker
- License: GPL-3.0-or-later
- Release 1.0.4: https://github.com/CaesarRulezzz/TunnelBroker/releases/tag/v1.0.4
```

---

## Что сделать руками

1. Форк [gitlab.com/fdroid/fdroiddata](https://gitlab.com/fdroid/fdroiddata).
2. В форке создать ветку `com.tunnelbroker`.
3. Добавить `metadata/com.tunnelbroker.yml` с содержимым из
   `fdroiddata/com.tunnelbroker.yml` (заголовок с комментариями можно оставить —
   `rewritemeta` в fdroiddata его сохранит).
4. Дождаться пайплайна в CI/CD форка. Он гоняет те же линтеры на настоящем
   `config/`, так что это финальная проверка.
5. Открыть MR с текстом выше.

## После отправки

- Упаковщик может задать вопросы — отвечать быстро, иначе MR закрывают
  по неактивности.
- Первая сборка идёт вручную на buildserver; если упадёт, в логе будет
  причина.
- После приёмки обновления подхватываются автоматически по новым тегам `v*`.

## Если понадобится RFP вместо MR

Трекер: [gitlab.com/fdroid/rfp](https://gitlab.com/fdroid/rfp/-/issues).
Шаблон просит `APPLICATION ID: com.tunnelbroker` и урезанный набор полей.
Подавать имеет смысл только если не хотите вести MR самостоятельно.
