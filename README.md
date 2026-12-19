# VeilDNS (`android-dns-switcher`)

Lightweight Android DNS-over-HTTPS (DoH) VPN switcher with a calm Material 3 Jetpack Compose UI and built-in latency benchmarking.

- **App Name:** VeilDNS
- **Package:** `com.veildns.app`
- **Min / Target / Compile SDK:** `26 / 35 / 35`
- **Tech Stack:** Kotlin 2.0.21, Jetpack Compose (Material 3), Navigation Compose, Hilt (KSP), Room (KSP), DataStore Preferences, OkHttp 4.12 (HTTP/2)

## Features

- **One-Tap Animated Orb:** Tactile Material 3 Home screen with animated disconnected, connecting (amber pulse), and connected (emerald glow) states, live uptime timer, and active stack indicator.
- **DNS-Only Local DoH Tunnel (Default):** Routes only dummy DNS server IPs (`10.111.222.2/32`, `fd00:1:fd00:1::2/128`) through Android's `VpnService` TUN interface. Regular app traffic bypasses the tunnel completely.
- **Loop & Bootstrap Prevention:** Custom `BootstrapDns` maps built-in DoH hostnames directly to their hardcoded IPv4/IPv6 addresses, and `ProtectingSocketFactory` calls `VpnService.protect(socket)` on every DoH socket.
- **Plain UDP Fallback:** Optional Standard UDP/IP DNS mode in Settings with zero packet interception overhead.
- **23 Built-in Providers:** Grouped across `Fast` (6), `Ad-Block` (6), `Security` (4), and `Family` (7) — plus Room-backed **Custom DNS** entries with validation.
- **Built-in Speed Test:** Parallel `example.com` A-record probes (2.5s timeout) with color-coded latency badges and one-tap sort by fastest.
- **Split Tunneling (App Bypass):** Play-friendly `<queries>` launcher app picker to exclude specific apps from VeilDNS.
- **System Integration:** Quick Settings Tile (`VpnTileService`), Start on Boot (`BootReceiver`), Captive Portal auto-pause, Private DNS strict-mode conflict warning, optional on-device Query Log, and Android 14+ `systemExempted` foreground service notification.

## DoH vs. Standard UDP

| | **DNS-over-HTTPS (DoH)** *(Default)* | **Standard UDP** |
| :--- | :--- | :--- |
| **Encryption** | Encrypted (HTTPS/TLS, port 443) | Unencrypted (UDP, port 53) |
| **Bypassing blocks** | Harder for ISPs/Wi-Fi to intercept or spoof | Easy to intercept, throttle, or block |
| **Latency** | Slightly higher first query (TLS), fast after via HTTP/2 reuse | Lowest raw latency (no handshake) |
| **Overhead** | Minimal local DNS-only TUN loop | Lowest — passes IPs directly to `addDnsServer()` |

## Architecture

```text
Mode A (DoH Tunnel, Default):
App DNS Query (UDP/53) ─► Local TUN (10.111.222.2 / fd00:1:fd00:1::2)
                       ─► TunPacketLoop + IpUdpPacketCodec
                       ─► DohResolver (OkHttp HTTP/2 POST, protected socket, BootstrapDns)

Mode B (Plain UDP Fallback):
App DNS Query ─► Provider IPv4/IPv6 via VpnService addDnsServer() (no routes)
```

## Build Setup & Requirements

No extra tools were installed globally — the build uses the following environment setup:

- **JDK 17** (required — Gradle 8.11.1 does **not** support JDK 27; if `java` on `PATH` points to JDK 27, Gradle fails with `27.0.1.0.2`)
  - Example used on Windows: `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot`
- **Android SDK** with:
  - Platform `android-35`
  - Build Tools `35.0.0` (and `34.0.0` compatible)
- **Gradle 8.11.1** (via Android Studio or `./gradlew` using `gradle/wrapper/gradle-wrapper.properties`)
- **Gitignored `local.properties`** at the project root pointing to your Android SDK:
  ```properties
  sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
  ```

### Build & Test Commands (Windows PowerShell)

```powershell
# Point this terminal to JDK 17 (if your default java is JDK 27)
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

# Stop any daemon started on a different JDK (one-time if you hit error 27.0.1.0.2)
.\gradlew --stop

# Run unit tests (packet codec, bootstrap DNS, provider catalog)
.\gradlew testDebugUnitTest

# Build debug APK -> app/build/outputs/apk/debug/veil-dns-debug.apk
.\gradlew assembleDebug
```

> To persist `JAVA_HOME` for new terminals:
> ```powershell
> [Environment]::SetEnvironmentVariable("JAVA_HOME", "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot", "User")
> ```
> Open a new PowerShell window afterwards.

## Installing the APK

After running `assembleDebug`, the APK is generated at:

```text
app/build/outputs/apk/debug/veil-dns-debug.apk
```

### Option 1: Install via ADB (recommended)

1. Enable **Developer Options** and **USB Debugging** on your Android device.
2. Connect the device via USB and run:
   ```powershell
   adb install -r .\app\build\outputs\apk\debug\veil-dns-debug.apk
   ```

### Option 2: Manual Sideload

1. Open the output folder:
   ```powershell
   explorer .\app\build\outputs\apk\debug
   ```
2. Copy `veil-dns-debug.apk` to your phone.
3. Tap the APK file on your phone and allow **"Install unknown apps"** when prompted.
4. Launch **VeilDNS**, tap the power orb, and approve the **VPN connection request** (plus notifications permission on Android 13+).

> **Tip:** If Chrome or Firefox still resolves domains directly, disable their built-in **"Secure DNS"** setting so VeilDNS handles browser queries too. If Android **Private DNS** is set to a strict hostname, VeilDNS shows a banner because system Private DNS can override VPN DNS.

## Build & Runtime Changes Made

- **Added `local.properties` (gitignored):** Configured `sdk.dir` so Gradle locates the local Android SDK (`android-35`).
- **Custom APK output name ([app/build.gradle.kts](app/build.gradle.kts)):** Added `base { archivesName.set("veil-dns") }` so builds output `veil-dns-debug.apk` (and `veil-dns-release.apk` / `veil-dns-release-unsigned.apk`).
- **Fixed disconnect crash ([DohResolver.kt](app/src/main/java/com/veildns/app/vpn/DohResolver.kt)):** Moved `dispatcher.cancelAll()`, `connectionPool.evictAll()`, and `executorService.shutdown()` off the main thread onto a daemon background thread wrapped in `runCatching`. Previously, closing OkHttp TLS sockets synchronously during `ACTION_DISCONNECT` / `onDestroy()` triggered `NetworkOnMainThreadException`, causing the app to crash/minimize on disconnect.
- **Updated [.gitignore](.gitignore):** Added `**/build/`, `keystore.properties`, `mapping.txt`, extra bytecode/OS/editor ignores, and kept `!gradle/wrapper/gradle-wrapper.jar` unignored.

## Verification

- `.\gradlew testDebugUnitTest assembleDebug` — **passed** (`BUILD SUCCESSFUL`)
- `.\gradlew assembleDebug` (after `archivesName` & disconnect fix) — **passed**, producing `veil-dns-debug.apk`

## License

Licensed under the [Apache License 2.0](LICENSE).
