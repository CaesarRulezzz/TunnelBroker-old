# Политика конфиденциальности / Privacy Policy

TunnelBroker, пакет `com.tunnelbroker`.

## Русский

Приложение не собирает, не передаёт и не продаёт персональные данные. У него нет
серверов, аккаунтов, рекламы, аналитики и трекеров.

**Что хранится на устройстве.** Настройки приложения — адреса и порты ваших
прокси, логины и пароли к ним, правила по доменам, порт локального сервера —
лежат одним JSON-файлом в приватном хранилище приложения
(`/data/data/com.tunnelbroker/shared_prefs/config.xml`). Доступ к этому каталогу
есть только у самого приложения. Данные не покидают устройство и удаляются вместе
с приложением.

**Что уходит в сеть.** Только трафик, который вы сами направляете в локальный
прокси, и служебные проверки живости прокси. Проверка — это запрос к
`www.gstatic.com/generate_204` (HTTP или TLS), выполненный **через ваш прокси**.
Никаких других адресов в коде нет. Содержимое вашего трафика приложение не
разбирает, не сохраняет и не логирует: оно пересылает байты между клиентом и
прокси.

**Диагностика.** Сообщения об ошибках пишутся в системный журнал Android
(logcat) и не сохраняются на диск. Доступ к журналу есть только у системы и у вас.

**Разрешения.** `INTERNET` — работа прокси. `ACCESS_NETWORK_STATE` — понять,
есть ли сеть. `FOREGROUND_SERVICE` и `FOREGROUND_SERVICE_SPECIAL_USE` — держать
туннель живым в фоне с уведомлением. `POST_NOTIFICATIONS` — показать это
уведомление. `RECEIVE_BOOT_COMPLETED` — автозапуск после перезагрузки, если вы
включили соответствующую галку. `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — по
вашей кнопке попросить систему не душить сервис.

**Дети.** Приложение не предназначено для детей и не собирает данных ни о ком.

**Изменения.** Если политика изменится, новая версия появится в этом файле и в
описании приложения.

Вопросы: укажите контактный адрес перед публикацией.

## English

The app collects, transmits and sells no personal data. It has no servers, no
accounts, no ads, no analytics and no trackers.

**Stored on the device.** App settings — your proxy addresses and ports, their
logins and passwords, per-domain rules, the local server port — live in a single
JSON file in the app's private storage
(`/data/data/com.tunnelbroker/shared_prefs/config.xml`). Only the app itself can
read that directory. The data never leaves the device and is removed with the
app.

**What goes over the network.** Only the traffic you yourself route into the
local proxy, plus liveness checks. A check is a request to
`www.gstatic.com/generate_204` (HTTP or TLS) made **through your proxy**. There
are no other addresses in the code. The app does not parse, store or log the
contents of your traffic: it relays bytes between the client and the proxy.

**Diagnostics.** Error messages go to the Android system log (logcat) and are
not written to disk. Only the system and you can read that log.

**Permissions.** `INTERNET` — to run the proxy. `ACCESS_NETWORK_STATE` — to know
whether there is a network. `FOREGROUND_SERVICE` and
`FOREGROUND_SERVICE_SPECIAL_USE` — to keep the tunnel alive in the background
with a notification. `POST_NOTIFICATIONS` — to show that notification.
`RECEIVE_BOOT_COMPLETED` — to autostart after a reboot, if you turned that
switch on. `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — to ask the system, on your
button press, not to throttle the service.

**Children.** The app is not intended for children and collects data about no
one.

**Changes.** If this policy changes, the new version will appear in this file
and in the app listing.

Questions: add a contact address before publishing.
