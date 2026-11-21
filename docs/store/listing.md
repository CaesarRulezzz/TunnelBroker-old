# Материалы для магазинов приложений

Готовый текст для Google Play / RuStore / F-Droid. Лимиты Google Play:
название ≤ 30, краткое описание ≤ 80, полное ≤ 4000 символов.

Приложение не содержит собственных прокси: пользователь вписывает свои.
Это сказано в первом абзаце — иначе установивший его человек получает
неработающее приложение и ставит одну звезду.

---

## Русский

**Название (30):**

```
TunnelBroker — SOCKS5 failover
```

**Краткое описание (80):**

```
SOCKS5-прокси на телефоне: свои апстримы, автопереключение на резерв
```

**Полное описание:**

```
TunnelBroker превращает телефон в локальный SOCKS5-прокси. Любое приложение, умеющее ходить через SOCKS5 — браузер, AdGuard, Telegram, — обращается к 127.0.0.1:1080, а дальше трафик уходит в ваши собственные внешние прокси. Основной упал — трафик молча уходит в резервный, и наоборот, когда основной оживёт.

Своих серверов у приложения нет. Это инструмент для тех, у кого уже есть один-два SOCKS5-прокси: домашний сервер, VPS, корпоративный шлюз. Купить подписку внутри нельзя, и это сделано намеренно.

ЧТО ОНО УМЕЕТ

• Резервирование. Основной и резервный прокси. Переключение на резерв — сразу, как только основной провалил две пробы подряд. Возврат на основной — после двух успешных проверок и десяти секунд тишины, чтобы не дёргаться на моргнувшей сети.
• Честная проверка живости. Приложение не смотрит «открыт ли порт»: оно проводит настоящий SOCKS5-handshake и запрашивает страницу через прокси. Прокси, который принимает соединение и молчит, считается лежащим.
• Три режима проверки на выбор. HTTP — 244 байта на пробу, самый экономный. TLS — проверяет ещё и сертификат, ловит подмену ответа. Комбинированный — HTTP на каждой проверке и TLS каждая пятая: дешёвый отказ при честной проверке. Рядом с каждым режимом написано, во что он обходится по трафику.
• Редкие проверки. Живой прокси проверяется раз в минуту, а при выключенном экране — раз в пять минут: приложение не жжёт батарею в кармане.
• Честный статус. Если проверка не проходит, а соединения при этом идут (так бывает с Tor), приложение не объявляет туннель сломанным: статус становится жёлтым — «Подключено, не проверено».
• Правила по домену и IP. example.com, *.example.com, подсеть 10.0.0.0/8 или один адрес 1.2.3.4 — через конкретный прокси, остальное — через активный. Если прокси правила лёг, цель уходит в резерв, а не в обрыв.
• Выход «напрямую». Правило может отправить домен мимо прокси — полезно для локальной сети и банков, которые не любят чужие адреса. Резерва у такого правила нет: если напрямую не вышло, соединение отклоняется, а не подменяется прокси.
• Пароль на локальный прокси. Если телефоном пользуются другие, закройте 127.0.0.1 логином и паролем: клиент без пароля получит отказ, а не тихий доступ.
• Работа в фоне. Уведомление с активным прокси и кнопкой выключения. Автозапуск при открытии приложения и после перезагрузки телефона — обе галки по отдельности.

ЧЕГО ОНО НЕ ДЕЛАЕТ

• Не поднимает VPN и не забирает у системы сеть. Туннель видят только те приложения, которым вы сами прописали прокси.
• Не содержит рекламы, аналитики и трекеров. Приложению некуда звонить, кроме ваших прокси: единственный внешний адрес в коде — страница проверки gstatic.com, и та идёт через ваш прокси.
• Не хранит логи. Диагностика идёт только в системный logcat, на диск ничего не пишется. Настройки лежат одним JSON в приватном хранилище приложения и никуда не отправляются.
• Не умеет GSSAPI и не маршрутизирует по гео или портам. Правила — по домену и IP-адресу/подсети; по имени IP-правило не проверяется (домен резолвит прокси или телефон, если правило ведёт напрямую).

КОМУ ЭТО НУЖНО

Тем, кто держит свой прокси и хочет, чтобы приложение на телефоне не замечало его перезагрузок. Тем, кто собирает цепочку: AdGuard VPN забирает трафик системы, TunnelBroker отдаёт его наружу в ваш прокси, а правила раскидывают домены по разным выходам.

Прокси не входят в комплект. Понадобится хотя бы один SOCKS5-сервер с логином и паролем или без.
```

---

## RuStore

Консоль RuStore: название ≤ 50, краткое описание ≤ 80, полное ≤ 4000 символов.

**Название (28):**

```
TunnelBroker — SOCKS5 failover
```

**Краткое описание (69) — рекомендуемое:**

```
SOCKS5-прокси на телефоне: свои серверы, резерв, правила, без рекламы
```

Упор на «свои серверы» в первых словах: в RuStore установивший приложение
человек первым делом решает, не подписка ли это. Слово «апстримы» из
универсального варианта выше на скриншоте в поиске непонятно.

Запасные варианты, если это не влезает или не нравится:

```
SOCKS5-прокси на телефоне: свои серверы, автопереключение на резерв   (67)
Свой SOCKS5-прокси на телефоне: резерв, правила по домену и IP, без рекламы (70)
Локальный SOCKS5-прокси с автопереключением на резервный               (56)
```

Полное описание — из раздела «Русский» выше, оно уже укладывается в 4000 символов.

---

## English

**Title (30):**

```
TunnelBroker — SOCKS5 failover
```

**Short description (80):**

```
Local SOCKS5 proxy with automatic failover between your own upstreams
```

**Full description:**

```
TunnelBroker turns your phone into a local SOCKS5 proxy. Any app that speaks SOCKS5 — a browser, AdGuard, Telegram — connects to 127.0.0.1:1080, and the traffic leaves through your own upstream proxies. When the primary dies, traffic quietly moves to the secondary, and back again once the primary recovers.

The app ships no servers of its own. It is a tool for people who already have one or two SOCKS5 proxies: a home server, a VPS, a corporate gateway. You cannot buy a subscription inside it, and that is on purpose.

WHAT IT DOES

• Failover. A primary and a secondary proxy. Traffic moves to the secondary as soon as the primary fails two probes in a row, and returns to the primary only after two successful checks and ten seconds of quiet — so a blinking network does not make it flap.
• Real liveness checks. The app does not ask "is the port open". It performs a real SOCKS5 handshake and fetches a page through the proxy. A proxy that accepts the connection and then goes silent counts as down.
• Three check modes. HTTP costs 244 bytes per probe and is the cheapest. TLS also validates the certificate and catches a swapped reply. Combined runs HTTP every 3 seconds and TLS once a minute: fast failure with an honest check. Each mode states its traffic cost right next to it.
• Per-domain rules. example.com or *.example.com goes through a specific proxy, everything else through the active one. If a rule's proxy dies, that domain falls back to the failover group instead of breaking.
• A password on the local proxy. If other people use the phone, lock 127.0.0.1 down with a login and password: a client without the password is refused rather than quietly let in.
• Background operation. A notification with the active proxy and a stop button. Autostart on app launch and after a phone reboot — two separate switches.

WHAT IT DOES NOT DO

• It does not bring up a VPN or take the network away from the system. Only apps you pointed at the proxy see the tunnel.
• No ads, no analytics, no trackers. It has nowhere to call but your proxies: the only outside address in the code is the gstatic.com check page, and that request goes through your proxy.
• No logs. Diagnostics go to the system logcat only, nothing is written to disk. Settings live in a single JSON blob in the app's private storage and are never uploaded.
• No GSSAPI, no routing by IP, geo or port. Rules are domain-only.

WHO IT IS FOR

People who run their own proxy and want their phone to stop noticing its reboots. People building a chain: AdGuard VPN captures system traffic, TunnelBroker hands it out through your proxy, and rules spread domains across different exits.

Proxies are not included. You will need at least one SOCKS5 server, with or without a login.
```

---

## Скриншоты

`docs/screenshots/ru/` и `docs/screenshots/en/`, по три кадра, 1080×1920 (9:16):

| Файл | Экран | Что подтверждает |
|---|---|---|
| `01-status.png` | Статус, туннель включён | порт, три открытых соединения, активный прокси с задержкой, оба прокси «доступен», три режима проверки с ценой в байтах, галки автозапуска, кнопка батареи |
| `02-proxies.png` | Прокси | основной и резервный, экспорт и импорт конфига, доступ к локальному прокси |
| `03-rules.png` | Правила | правило `*.example.com` → Amsterdam |

Каждый кадр — экран целиком, без прокрутки: все три экрана влезают в 9:16 при
плотности 330 (1440×2560, снимали в 1,33× и уменьшали до 1080×1920 — так текст резче).
Latency в кадрах настоящая — эмулятор ходил через два локальных SOCKS5-сервера,
поэтому цифры 101–134 мс это замеренная задержка, а не нарисованная.
Сняты с релизной сборки 1.0.0.

Порядок для магазина: `01`, `02`, `03`. Google Play просит минимум 2 скриншота
телефона, максимум 8; первые два показывает в поиске.
