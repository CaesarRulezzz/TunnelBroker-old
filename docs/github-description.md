# Description для репозитория GitHub

Заполняется в **Settings → General → Description** (или через карандаш
рядом с названием репозитория). Поле принимает до 350 символов; в списках
репозиториев GitHub показывает около 160, поэтому смысл уложен в начало.

Токен с правом `Contents: write` не может менять настройки репозитория —
API требует `Administration: write` и отвечает `403`. Поэтому значения ниже
вставляются руками.

## Описание (ru)

```
Локальный SOCKS5-прокси для Android: ваши серверы, автопереключение на резервный, правила по домену и IP. Без VPN, рекламы и своих серверов.
```

140 символов. Первые ~160 знаков — то, что видно в поиске и списке репозиториев.

## Описание (en)

Если аудитория англоязычная, разумнее английский вариант: README по умолчанию
русский, но описание видят в поиске и в списках, где язык профиля не помогает.

```
Local SOCKS5 proxy for Android: your own upstreams, automatic failover to a backup, per-domain and per-IP rules. No VPN, no ads, no servers of its own.
```

151 символ.

## Website

```
https://github.com/CaesarRulezzz/TunnelBroker/releases/latest
```

Поле **Website** пустое. Ссылка на последний релиз полезнее, чем на сам
репозиторий, — человек попадает сразу на кнопку скачивания.

## Topics

Вставляются в **Settings → General → Topics** по одному. Лимит GitHub —
20 тем, каждая ≤ 50 символов, только строчные буквы, цифры и дефис.

Текущий набор пришёл от GitHub по умолчанию (`tunnel`, `tunneling`,
`tunneling-proxies`, `tunnels`) — он про туннелирование в общем, а не про
SOCKS5-прокси, и по нему приложение не найдут.

Заменить на:

```
android
socks5
proxy
socks5-proxy
vpn
failover
kotlin
jetpack-compose
material-you
fdroid
privacy
android-app
no-ads
open-source
networking
proxy-server
adguard
network
```

18 тем. `vpn` и `adguard` — не про то, чем приложение является, а про то, с чем
его ищут и используют: пользователи приходят из связки «VPN + локальный
прокси».

## Если появится токен с Administration: write

Тогда оба поля выставляются одной командой:

```bash
TOKEN=... REPO=CaesarRulezzz/TunnelBroker

curl -sS -X PATCH \
  -H "Authorization: Bearer $TOKEN" \
  -H "Accept: application/vnd.github+json" \
  "https://api.github.com/repos/$REPO" \
  -d '{"description":"Локальный SOCKS5-прокси для Android: ваши серверы, автопереключение на резервный, правила по домену и IP. Без VPN, рекламы и своих серверов.","homepage":"https://github.com/CaesarRulezzz/TunnelBroker/releases/latest"}'
```

Темы выставляются отдельным запросом — эндпоинт другой:

```bash
curl -sS -X PUT \
  -H "Authorization: Bearer $TOKEN" \
  -H "Accept: application/vnd.github+json" \
  "https://api.github.com/repos/$REPO/topics" \
  -d '{"names":["android","socks5","proxy","socks5-proxy","vpn","failover","kotlin","jetpack-compose","material-you","fdroid","privacy","android-app","no-ads","open-source","networking","proxy-server","adguard","network"]}'
```

Право `Administration: write` шире, чем нужно для релизов, поэтому по умолчанию
я его не просил. Если выдадите — выставлю сам и проверю результат.
