# VeilDNS (`android-dns-switcher`)

Lightweight Android DNS-over-HTTPS (DoH) VPN switcher with a calm Material 3 Jetpack Compose UI and built-in latency benchmarking.

- **App Name:** VeilDNS
- **Package:** `com.veildns.app`
- **Min / Target / Compile SDK:** `26 / 35 / 35`
- **Tech Stack:** Kotlin 2.0, Jetpack Compose (Material 3), Navigation Compose, Hilt (KSP), Room (KSP), DataStore Preferences, OkHttp 4.x (HTTP/2)

## Features

- **One-Tap Animated Orb:** Tactile Material 3 Home screen with animated disconnected, connecting (amber pulse), and connected (emerald glow) states, live uptime timer, and active stack indicator.
- **DNS-Only Local DoH Tunnel (Default):** Routes only dummy DNS server IPs (`10.111.222.2/32`, `fd00:1:fd00:1::2/128`) through Android's `VpnService` TUN interface. Regular app traffic bypasses the tunnel completely.
- **Loop & Bootstrap Prevention:** Custom `BootstrapDns` maps built-in DoH hostnames directly to their hardcoded IPv4/IPv6 addresses, and `ProtectingSocketFactory` calls `VpnService.protect(socket)` on every DoH socket.
- **Plain UDP Fallback:** Optional Standard UDP/IP DNS mode in Settings with zero packet interception overhead.
- **23 Built-in Providers:** Grouped across `Fast` (6), `Ad-Block` (6), `Security` (4), and `Family` (7) — plus Room-backed **Custom DNS** entries with validation.
- **Built-in Speed Test:** Parallel `example.com` A-record probes (2.5s timeout) with color-coded latency badges and one-tap sort by fastest.
- **Split Tunneling (App Bypass):** Play-friendly `<queries>` launcher app picker to exclude specific apps from VeilDNS.
- **System Integration:** Quick Settings Tile (`VpnTileService`), Start on Boot (`BootReceiver`), Captive Portal auto-pause, Private DNS strict-mode conflict warning, optional on-device Query Log, and Android 14+ `systemExempted` foreground service notification.

## Architecture

```text
Mode A (DoH Tunnel, Default):
App DNS Query (UDP/53) ─► Local TUN (10.111.222.2 / fd00:1:fd00:1::2)
                       ─► TunPacketLoop + IpUdpPacketCodec
                       ─► DohResolver (OkHttp HTTP/2 POST, protected socket, BootstrapDns)

Mode B (Plain UDP Fallback):
App DNS Query ─► Provider IPv4/IPv6 via VpnService addDnsServer() (no routes)
```

## Build & Test

Open this repository in **Android Studio** (or use a local Gradle 8.11.1+ / Android SDK 35 environment):

```bash
# Run unit tests (packet codec, bootstrap DNS, provider catalog)
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

> Note: Gradle wrapper scripts (`gradlew` / `gradlew.bat` / `gradle-wrapper.jar`) can be generated locally with `gradle wrapper` or synced directly from Android Studio, which automatically configures the wrapper for `gradle/wrapper/gradle-wrapper.properties`.

## License

Licensed under the [Apache License 2.0](LICENSE).
