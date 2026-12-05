<div align="center">

# TunnelBroker

**Your proxy stays reachable — even when the server does not.**

[![Release](https://img.shields.io/github/v/release/CaesarRulezzz/TunnelBroker?style=flat&logo=github&label=Release)](https://github.com/CaesarRulezzz/TunnelBroker/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#)
[![F-Droid](https://img.shields.io/badge/F--Droid-pending-lightgrey)](#installation)

[Русский](README.md) · **English**

<a href="https://github.com/CaesarRulezzz/TunnelBroker/releases/latest">
  <img src="docs/badges/github-en.svg" alt="Download from GitHub" height="56">
</a>
&nbsp;&nbsp;
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522com.tunnelbroker%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252FCaesarRulezzz%252FTunnelBroker%2522%252C%2522author%2522%253A%2522CaesarRulezzz%2522%252C%2522name%2522%253A%2522TunnelBroker%2522%257D">
  <img src="docs/badges/obtainium-en.svg" alt="Get it on Obtainium" height="56">
</a>

</div>

---

## What is this?

If you run your own proxy server — at home, on a VPS, or at work — you know the pain. The server drops for a minute and every app on your phone goes dead. Nothing works until you switch everything to a backup by hand.

TunnelBroker takes care of that. Your phone gets a local proxy at `127.0.0.1:1080`, and apps that use it never notice the server rebooting.

> [!IMPORTANT]
> **The app has no servers of its own.** This is not a VPN subscription. You need at least one SOCKS5 proxy — your own or one from someone you trust.

## What it does

| | |
|---|---|
| **Switches by itself** | A primary proxy and a backup. The primary breaks — work continues through the backup. It returns — the app waits for two successful checks and ten seconds of quiet, so it does not flap on a network that blinks. |
| **Checks for real** | Not "is the port open". The app really fetches a page through your proxy. A server that accepts the connection and stays silent counts as broken. |
| **Looks after your battery** | A live proxy is checked once a minute, once every five minutes with the screen off. |
| **Never lies about status** | The check fails while connections still work — this happens with Tor. The status turns yellow: "Connected, not verified". |
| **Routes by site** | `example.com` always through this proxy, everything else through the main one. Or straight out, bypassing the proxy — handy for a home network and banks that dislike foreign addresses. |
| **Runs in the background** | A notification with the current proxy and a stop button. Autostart on app launch and after reboot — two separate switches. |
| **Locks with a password** | If other people use the phone, set a login and password: without them, nothing connects. |

<details>
<summary>
  <img src="fastlane/metadata/android/en-US/images/featureGraphic.png" width="640" alt="TunnelBroker — click to see the screenshots">
  <br>
  <sub>Screenshots — click to expand</sub>
</summary>

<br>

<table>
  <tr>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="240" alt="Status screen: tunnel is on"><br><sub><b>Status</b><br>tunnel on,<br>both proxies reachable</sub></td>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="240" alt="Proxies screen: primary and backup"><br><sub><b>Proxies</b><br>primary and backup,<br>password on the local proxy</sub></td>
    <td align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="240" alt="Rules screen: a per-domain rule"><br><sub><b>Rules</b><br>a domain pinned<br>to one proxy</sub></td>
  </tr>
</table>

</details>

## What it does not do

- **No VPN.** It does not take the network away from the system. Only apps you pointed at the proxy see the tunnel.
- **No ads, no analytics, no trackers.** The only outside address is a check page, and even that goes through your proxy.
- **No logs.** Diagnostics go to the system log only, nothing is written to disk. Settings live in private storage and are never uploaded.
- **No subscription.** There is nothing to buy inside, and that is on purpose.

## Installation

### Obtainium (recommended)

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps straight from their releases and tells you about updates. Tap the button above — it opens Obtainium with TunnelBroker pre-filled, and you confirm with one tap.

### GitHub Releases

Download the APK from the [latest release](https://github.com/CaesarRulezzz/TunnelBroker/releases/latest) and open it. Android will ask permission to install from this source.

Every release ships with `SHA256SUMS.txt`. To verify:

```bash
sha256sum -c SHA256SUMS.txt
```

### F-Droid

Submission to the official index is in progress. Once accepted, search for `com.tunnelbroker`.

> [!NOTE]
> **Signatures differ between channels.** F-Droid builds the app from source and signs it with its own key; the GitHub build is signed with the project key. Switching between them means reinstalling, and settings are lost. Pick one channel.

## Getting started

1. **Proxies** — add your SOCKS5 servers: host, port, name. Mark one as primary and one as backup.
2. **Status** — flip the switch and set the local port (1080 by default). If the port is busy, try 1088.
3. **Your client** — point it at `127.0.0.1:1080` and turn on DNS over the proxy, otherwise names resolve around it. In Firefox this is "Proxy DNS when using SOCKS5".

**Rules** tie a domain or an IP range to a specific proxy. `*.example.com`, `10.0.0.0/8`, `1.2.3.4` — all supported.

## Build

You need JDK 17+, Android SDK platform **android-37.0** and build-tools 37.0.0. Note the platform package name: there is no `android-37`.

```bash
export JAVA_HOME=/opt/android-studio/jbr
export ANDROID_HOME=$HOME/Android/Sdk

./gradlew :app:assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest  # unit tests, no device needed
./gradlew :app:assembleRelease    # R8 + resource shrinking
```

`local.properties` with `sdk.dir` is created by hand and is not committed.

Release builds are signed by CI from the `v<version>` tag — see [docs/release.md](docs/release.md).

## How it works

- **Probing** is a real SOCKS5 handshake plus a page fetch, not a bare TCP connect. A live proxy is checked once a minute, once every five minutes with the screen off; when the screen turns on, the check runs immediately.
- **Failover** to the backup is instant. Returning to the primary waits for two successful checks and ten seconds of quiet.
- **Established connections do not migrate** when the proxy switches.
- **Domain from SNI.** When a client sends only an IP — which AdGuard does when a browser goes through it — the domain is read from the first bytes: TLS SNI or the HTTP `Host` header. In fake-IP mode the address does not exist outside, so only the proxy can resolve it.

## Limitations

- Only username/password auth (RFC 1929). No GSSAPI.
- Listens on `127.0.0.1` (IPv4) only. A client resolving `localhost` to `::1` will not reach it — use the numeric address.
- Rules match by domain and by IP/CIDR; no geo, no ports. An IP rule is not checked against a domain, because the local address is unknown — the proxy resolves it.
- Failover timings are hardcoded in `FailoverCfg`; there is no settings screen for them.
- Autostart after reboot depends on vendor restrictions (MIUI/EMUI throttle background services).

## License

GPL-3.0-or-later — see [LICENSE](LICENSE).

<div align="center">
<sub>Made for people who run their own proxy.</sub>
</div>
