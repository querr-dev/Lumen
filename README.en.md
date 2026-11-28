<div align="center">

<img src="docs/assets/banner.png" alt="Lumix — Modern Material 3 Expressive VPN Client" width="100%" />

<br />

[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/querr-dev/Lumix/releases/latest)
[![Android TV](https://img.shields.io/badge/Android_TV-7.0%2B-4285F4?style=for-the-badge&logo=androidtv&logoColor=white)](https://github.com/querr-dev/Lumix/releases/latest)
[![Windows](https://img.shields.io/badge/Windows-10%2F11_x64-0078D6?style=for-the-badge&logo=windows&logoColor=white)](https://github.com/querr-dev/Lumix/releases/latest)
[![Core](https://img.shields.io/badge/Core-sing--box_%7C_Xray-8E7CC3?style=for-the-badge)](https://github.com/SagerNet/sing-box)
[![Telegram Channel](https://img.shields.io/badge/Telegram-Channel-26A5E4?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/lumix_dev)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)
[![Support](https://img.shields.io/badge/Support-DonationAlerts-F57C00?style=for-the-badge)](https://www.donationalerts.com/r/querrka)

[Русский](README.md) · **English**

**Lumix** (`app.querr.lumix`) is a fast, modern, and minimalist VPN client crafted in the **Material 3 Expressive** aesthetic for **Android**, **Android TV**, and **Windows**.

[Download Latest Release](https://github.com/querr-dev/Lumix/releases/latest) · [Report an Issue](https://github.com/querr-dev/Lumix/issues) · [Support the Project](https://www.donationalerts.com/r/querrka)

</div>

---

## Features

- **Unified design and user experience across every device** — fluid Material 3 Expressive spring animations, morphing connection button, live wavy traffic indicator, and instant UI responsiveness.
- **Broad protocol support:**
  - `VLESS` (`REALITY`, `TLS`, `WebSocket`, `gRPC`, `HTTPUpgrade`, `XHTTP` / `SplitHTTP`)
  - `Hysteria 2` / `Hysteria` (full-speed UDP/QUIC without artificial bandwidth caps)
  - `TUIC`, `Trojan`, `VMess`, `Shadowsocks`, `WireGuard` (URIs and `.conf` files), `SOCKS5`, `HTTP(S)`
- **First-class subscription support:**
  - Displays used and total traffic, expiration date, provider descriptions/announcements, and quick action buttons for the subscription portal and support channel (including Telegram).
  - Optional device `HWID` & OS info headers (enabled by default for device-bound panels, easily toggled off in Settings), scheduled background sync, and refresh on launch.
- **Smart latency testing & auto-select:**
  - Real latency measurements (TCP and proxy URL-test, including accurate QUIC/UDP probing).
  - Automatic filtering of special/mobile LTE bypass routes during auto-selection, plus one-tap manual per-server exclusion/inclusion.
- **Flexible routing modes:**
  - *All Traffic* — tunnel all network connections.
  - *Bypass RU & LAN* — direct routing for local network and regional addresses.
  - *Per-App Split Tunneling* — route only selected apps or exclude specific apps (Android packages or Windows `.exe` processes).
- **Built-in automatic updates:**
  - Automatic and manual update checks powered by a lightweight `update.json` manifest with `SHA-256` integrity verification, in-app download progress, and one-click installation.

---

## Platforms

### Android (Phones & Tablets)
- Release package: **`Lumix-<version>-release.apk`** (`arm64-v8a` & `armeabi-v7a`, Android 8.0+).
- Instant import of subscriptions and proxy keys from clipboard, local files (`.conf`, `.json`, `.txt`), deep links, and the built-in camera QR scanner.
- **Quick Settings Tile** — toggle your VPN connection in a single tap straight from the Android notification shade.
- Per-app split tunneling (*Allowlist* and *Blocklist* modes).

### Android TV (TVs & Streaming Boxes)
- Dedicated lightweight package: **`LumixTV-<version>-release.apk`** *(also compatible with manual sideloading as `apptv-realese.apk`; optimized for `armeabi-v7a` for a compact footprint across both 32-bit and 64-bit Android TV 7.0+ devices)*.
- **Instant QR Subscription Pairing:** scan the on-screen TV QR code using the **Lumix** mobile app over your local network (Wi-Fi / Ethernet) to transfer subscriptions in seconds — no tedious URL typing with a TV remote.
- **Full D-pad Remote Navigation:** purpose-built 10-foot interface with rail navigation, clear focus highlights, dedicated remote-friendly auto-select exclusion buttons, and on-screen QR codes for external links.

### Windows (10 / 11 x64)
- Branded installer: **`Lumix-Windows-Setup.exe`**
  - Default installation path: `C:\Program Files\Querr\Lumix`
  - User data, subscriptions, themes, and logs: `%LOCALAPPDATA%\Querr\Lumix`
  - One-click silent self-updating with automatic restart.
- **Selectable core engine in Settings:**
  1. **`sing-box` (Default)** — the primary recommended core natively supporting `VLESS`, `Hysteria / Hysteria 2`, `TUIC`, `WireGuard`, `Trojan`, `VMess`, and `Shadowsocks`.
  2. **`Xray (Beta)`** — optional `Xray-core` engine marked as *Beta* in Settings (along with transparent native handling of `XHTTP` / `SplitHTTP` transports).
- **Two Windows tunnel modes:**
  - *System Proxy* (`127.0.0.1:2080`) — lightweight proxy mode without virtual network adapters.
  - *TUN Interface (`Wintun`)* — system-wide Layer 3 virtual adapter handling all TCP/UDP/QUIC traffic with routing-loop protection and `.exe` split tunneling.
- Modern Material 3 system tray popup and global shortcuts: `Ctrl+K` (connect/disconnect), `Ctrl+P` (ping servers), `Ctrl+R` (refresh subscriptions).

---

## Customization: Themes, Wallpapers & App Icons

Navigate to **Settings → Themes & Wallpapers** to tailor every visual detail:

- **Visual styles & Monet switch:**
  - Built-in **Material You Expressive** and **Classic Strict** presets (System, Dark, and Light).
  - Dedicated **Dynamic Colors (Monet)** toggle — enjoy the full Material You Expressive layout either adapted to your device's system wallpaper/accent color or with Monet turned off using Lumix's signature indigo palette.
- **Custom Theme Editor:**
  - Build your own themes with an interactive 2D HSV color picker, quick color presets, style toggles, and a live mini-dashboard preview.
- **JSON Theme Export & Import:**
  - Export any custom theme to a `.json` file and share or import it across Android phones, tablets, and Windows PCs.
- **In-App Wallpapers:**
  - Set custom background images globally or per custom theme with smooth scrim brightness/opacity control.
- **Launcher Icon Switcher & Icon Monet Toggle:**
  - Choose from 4 built-in dark launcher icons on Android using Lumix's signature palette by default, with an optional **Dynamic Colors (Monet)** switch to adapt the launcher icon to your system wallpaper whenever desired.

---

## Credits & Acknowledgments

**Lumix** stands on the shoulders of great open-source software. Special thanks to the authors and maintainers of the core components used in this project:

- **[SagerNet / nekohasekai](https://github.com/SagerNet/sing-box)** — for the universal, high-performance **[sing-box](https://github.com/SagerNet/sing-box)** proxy platform.
- **[Project X / XTLS](https://github.com/XTLS/Xray-core)** — for **[Xray-core](https://github.com/XTLS/Xray-core)** and advancing modern protocols such as `VLESS`, `REALITY`, and `XHTTP`.
- **[Hiddify](https://github.com/hiddify)** — for open-source Android `libbox` integration libraries.
- **[WireGuard Project](https://www.wintun.net/)** — for the high-performance **Wintun** Layer 3 TUN driver for Windows.

---

## Support the Project

If you find **Lumix** useful, you can support ongoing development and future releases:

- **DonationAlerts:** [donationalerts.com/r/querrka](https://www.donationalerts.com/r/querrka)
- Give the repository a ⭐ on [GitHub](https://github.com/querr-dev/Lumix) to help more people discover it!

---

## License

Copyright © 2026 **[Querr](https://github.com/querr-dev)**.

This project is licensed under the **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)**. Any distribution of modified versions or derivative works must preserve original copyright attribution and be released as open-source software under the same `GPL-3.0` license.
