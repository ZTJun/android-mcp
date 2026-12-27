<div align="center">

  <h1>Android MCP</h1>

  <img src="https://img.shields.io/badge/license-NCRL--1.0-green" alt="License">
  <img src="https://img.shields.io/badge/platform-Android%2012+-blue" alt="Platform">

</div>

> **Source-available · [NCRL-1.0](LICENSE)** — Applies to original project material. Third-party material retains its own terms. Commercial linking is subject to §2.
> **AI use:** Check §§3–5 before training, evaluation or runtime integration. Covered parties may have to publish affected model weights and inference code.


<br>

> [!NOTE]
> This README may lag behind the Simplified Chinese version. The Chinese
> version is authoritative: [README.zh-CN.md](README.zh-CN.md).

# Android MCP

An **MCP Server** app that runs on your Android phone. It lets AI agents control the
phone in real time. UI snapshots, taps, swipes, Chinese text input, screenshots, and app
management are all exposed through the standard MCP protocol. Any MCP client can use it
as a remote plugin.

```
Runs on the phone. No computer is required.
Realtime-first: UI snapshots take ~30 ms in 99% of cases. The fallback channel takes ~2 s.
Dual-channel: a11y + Shizuku shell, with automatic fallback.
```

## Features

- **Realtime-first**: UI snapshots use the AccessibilityService event-driven registry
  (measured at 30-40 ms), not polling.
- **Dual-channel fallback**: AccessibilityService (gestures, Chinese input, screenshots)
  and Shizuku (uiautomator, input, screencap, pm) back each other up. At startup, an
  automatic benchmark picks the fastest channel per operation. The benchmark tests
  read-only operations only.
- **Runs locally**: the MCP server is embedded in the APK (Ktor Netty + the official MCP
  Kotlin SDK). It runs as a foreground service. No computer is needed.
- **LAN TLS**: HTTPS is enabled by default for LAN binding (a self-signed device
  certificate with a SHA-256 fingerprint). The token is never exposed in plaintext.
- **Remote plugin**: standard MCP Streamable HTTP (`/mcp`) with Bearer token auth. Any
  standards-compliant agent platform can connect.
- **Robust**: the expected server state is persisted. The server auto-recovers after the
  process is killed. Token changes apply without restarting the server. When a11y
  disconnects, a notification guides the user back to the settings.
- **Observable logs**: a separate process serves log endpoints. Use `:8081/logs?tail=N`
  or the `/logs/stream` SSE live stream. The log service is fully separate from the MCP
  protocol.
- **Debug mode**: optional no-token endpoints (MCP and logs) and a bind address choice
  (localhost / LAN / public). Disabled by default, and localhost-only when enabled.
- **Full UI**: Material Design 3 (dynamic color with a baseline fallback). Five tabs:
  MCP / Device / Features / Logs / Settings. The MCP tab shows a security card (certificate
  fingerprint and token, tap to expand) and QR-code onboarding. The Features tab is the
  feature matrix: one checkbox per channel per operation, grayed out where a channel has no
  implementation, with a snackbar that links to the Device tab when you enable an
  unavailable channel. The Device tab shows benchmarks and channel health. The Logs tab
  has a line-count selector and a refresh action. The Settings tab holds appearance,
  debug, ticker, observability, and about entries.
- **Dynamic tools**: the matrix re-registers MCP tools as you toggle channels
  (`tools/listChanged`).
- **37 tools**: 26 new tools were added to the base set of 11. They cover 7 categories:
  system actions, queries, clipboard, files, gestures, network, and notifications. See the
  table below. `get_device_state` gained battery/network/orientation fields. `take_snapshot`
  supports `focusedOnly` and `depthLimit` filters.
- **Observability**: the observability page in Settings shows the session count and the
  SSE connection count. The session limit is configurable (1-32, default 8). New sessions
  above the limit get a 429 response. The WatchDog detects ticker stalls (no progress for
  5 seconds) and can restart the server after 3 consecutive stalls. This option is off by
  default.

## Architecture

```
┌────────────────────────────────────────────┐
│  Android App (Kotlin, minSdk 31)          │
│  ┌───────────────┐   ┌──────────────────┐  │
│  │  MCP Server   │   │ AccessibilitySrvc│  │
│  │ (Kotlin SDK + │──▶│ ── realtime elem. │  │
│  │  Ktor Netty)  │   │ ── registry      │  │
│  │               │   │ ── event stream  │  │
│  └──────┬────────┘   └──────────────────┘  │
│         │ calls                            │
│  ┌──────▼────────────────────────────────┐ │
│  │ ChannelRouter (benchmark + fallback)  │ │
│  │  ├─ AccessibilityController (realtime)│ │
│  │  └─ ShizukuController (shell)         │ │
│  └────────────────────────────────────────┘ │
│  Foreground service (connectedDevice)       │
└────────────────────────────────────────────┘
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full chain: service startup,
request handling, routing, and responses.

## Quick start

Use Android 12 (API 31) or later. Read the [privacy notice](PRIVACY.md) and
[permission guide](docs/PERMISSIONS.md) before you grant access. Both documents are in Simplified Chinese.

### Install a release

Select a version on [GitHub Releases](https://github.com/ZTJun/android-mcp/releases).
The current release is a prerelease. Expand **Assets** for that version.
Download one APK and the `.sha256` file for the same version.

| Device | APK filename suffix |
|---|---|
| 64-bit ARM device | `-arm64.apk` |
| x86_64 device or emulator | `-x86_64.apk` |
| Unknown architecture | `-universal.apk` |

Verify the checksum as described in the [release guide](docs/RELEASE.md).
Then open the APK on the device to install it. Earlier versions can have different filenames.

### Build and install from source

Use JDK 17, Android SDK Platform 35, and Platform-Tools.
Set `ANDROID_HOME` and include `adb` in `PATH`.
Connect one device with debugging authorised or start one emulator.
Run these commands from the repository root:

```bash
./gradlew :app:assembleDebug
adb install app/build/outputs/apk/debug/app-universal-debug.apk
```

In Windows Command Prompt, use `gradlew.bat` instead of `./gradlew`.
The build also produces `app-arm64-v8a-debug.apk` and `app-x86_64-debug.apk`.
The `app-debug` archive from continuous integration (CI) contains all three APKs.

> ⚠️ WARNING: Debug and release builds have different signatures. One cannot update the other.
> Uninstallation deletes app data, including the access token and LAN certificate.
> Use a separate emulator for debug builds.

### First-time setup (guided in the app)

1. Follow the onboarding to enable **accessibility** (realtime UI tree + gestures).
2. Install and start [Shizuku](https://shizuku.rikka.app/) (wireless debugging or root).
   This provides shell-level operations. On Android 17, MediaTek, or Android TV devices,
   use the [thedjchi fork](https://github.com/thedjchi/Shizuku) of Shizuku. The daemon side
   is enhanced, and the API protocol stays compatible.
3. Generate the **access token**. All MCP calls must include it.

### Start the server

Open the Server tab and turn the switch on. The foreground service starts and listens on
`http://<host>:8080/mcp`. By default, it binds to localhost (127.0.0.1) only. Use the
debug mode in the Features tab to bind to the LAN.

### Secure LAN access (TLS)

With a LAN bind (Features tab → debug mode → bind address = LAN or public), **HTTPS is on
by default**. The service also listens on `https://<phone-ip>:8443/mcp`. The certificate
is self-signed and unique per device.

The Server tab shows everything you need to connect:

- **Address**: `https://<phone-ip>:8443/mcp`
- **Certificate fingerprint**: SHA-256 (colon-separated, uppercase). This is the
  **trust anchor** for the self-signed certificate. Verify it manually before the first
  connection.
- **QR code**: it encodes the full connection string
  `https://<ip>:8443/mcp?token=<token>&fp=<fingerprint>`. A token in the URL is accepted
  only over HTTPS. Plain HTTP rejects it.

Client trust options:

```bash
# Strict check with the fingerprint from the app (recommended)
MCP_FP="AA:BB:CC:..." MCP_URL=https://<ip>:8443/mcp python3 scripts/mcp.py

# Skip the check (debug only; without the fingerprint you may be attacked)
MCP_INSECURE=1 MCP_URL=https://<ip>:8443/mcp python3 scripts/mcp.py
```

Token: use the `Authorization: Bearer <token>` header (recommended). The
`?token=<token>` URL parameter works only over HTTPS.

## MCP tools

### Base tools (11)

| Tool | Description |
|---|---|
| `take_snapshot` | Nested JSON UI tree with stable element IDs. `focusedOnly` returns the focused path only. `depthLimit` limits the tree depth. |
| `take_screenshot` | PNG screenshot. `annotated=true` draws numbered boxes on elements. Supports scaling. |
| `wait_for_element` | Wait for an element to appear or disappear by text/contentDesc/resourceId. Event-driven, not polling. |
| `tap` / `swipe` / `long_press` / `double_tap` | Interact by coordinates or element ID. |
| `type_text` | Text input. The a11y channel supports Chinese. The Shizuku channel is ASCII-only. |
| `press_key` | 17 keys: home, back, enter, volume, and more. |
| `get_device_state` | Device, screen, foreground app, channel health, plus battery, network, and orientation. |
| `list_installed_apps` | List of user-installed apps (Shizuku-only). |

### Extended tools (26)

**System actions (5)**

| Tool | Description |
|---|---|
| `open_app` | Launch an app by package name (use `list_installed_apps` to find it). |
| `open_notifications` | Open the notification shade. |
| `open_quick_settings` | Open Quick Settings. Channel semantics: a11y opens QS directly. Shizuku opens the system settings panel (AOSP shell has no QS command). |
| `dismiss_keyboard` | Hide the soft keyboard (Shizuku-only). |
| `close_app` | Force-stop an app (Shizuku-only). Do not call it with this app's own package name: it kills the MCP server. The server auto-recovers, but sessions are lost. |

**Queries (3, pure app capabilities, no channel parameter)**

| Tool | Description |
|---|---|
| `find_nodes` | Exact-match search in the current UI tree by text/contentDesc/resourceId (AND conditions). |
| `get_node_details` | Full node info by stable ID, including the subtree. |
| `wait_for_idle` | Wait until the a11y event stream is quiet. No polling delay. |

**Clipboard (2, pure app capabilities)**

| Tool | Description |
|---|---|
| `get_clipboard` | Read the clipboard. Android 10+ restricts background reads. The `source` field tells you how it was read. |
| `set_clipboard` | Write text to the clipboard. |

**Files (6, Shizuku-only. Path whitelist: `/sdcard/`, `/storage/emulated/0/`, `/data/local/tmp/`)**

| Tool | Description |
|---|---|
| `list_files` | List a directory (`recursive=true` to recurse). |
| `read_file` | Read text (`maxBytes` limit; oversize reads are truncated and flagged `truncated`). |
| `write_file` | Overwrite a file (parent directories are created; content ≤64KB). |
| `append_file` | Append to a file (the file is created if it does not exist). |
| `delete_file` | Delete a file or directory (recursive for directories, irreversible). |
| `download_file` | Download an http(s) file to the device (in-process: 20MB limit, 30s timeout). |

**Gestures (2)**

| Tool | Description |
|---|---|
| `scroll` | Scroll one screen in a direction (up/down/left/right, adjustable ratio). |
| `pinch` | Two-finger pinch zoom (Shizuku-only; scale<1 to zoom out, scale>1 to zoom in). |

**Network (2)**

| Tool | Description |
|---|---|
| `get_network_usage` | Per-app rx/tx bytes for the current calendar month. With usage access granted, it uses NetworkStatsManager. Otherwise it uses the dumpsys path. On Android 14+ that path has no data, so it returns `granted=false` with guidance. |
| `list_tcp_connections` | A momentary snapshot of the device TCP connections (tuples, state, uid; Shizuku-only). |

**Notifications (6, NLS primary channel + Shizuku fallback channel)**

| Tool | Description |
|---|---|
| `notification_list` | Active notifications (merged from both channels, deduplicated; includes actions and reply flags). |
| `notification_open` | Open a notification (fires the contentIntent; NLS only). |
| `notification_dismiss` | Dismiss a notification (NLS only). |
| `notification_snooze` | Snooze a notification (NLS or Shizuku `cmd notification snooze`). |
| `notification_action` | Trigger a notification action button (NLS only). |
| `notification_reply` | Inline reply to a notification (NLS only). |

Tools with channel support accept `channel: "auto" | "accessibility" | "shizuku"` to force
a channel. Shizuku-only tools have only the shell implementation. Pure app capability
tools (queries, clipboard, network usage) do not use channel routing.

### Notification tool authorization

The notification tools need the **notification access** permission (NLS). Two system
behaviors to note:

- **Android 13+**: the first grant on a sideloaded app can be blocked by the
  "Restricted settings" system. Open the app info page and allow restricted settings
  first. Then grant notification access.
- **Android 15+**: sensitive notifications (such as 2FA codes) are masked for untrusted
  listeners. The system replaces their title and text. The Shizuku fallback channel
  (`cmd notification list/get`) is not affected by this masking, and it reads the full
  text without the permission. It needs a running Shizuku and the Shizuku channel enabled
  for notifications in the feature matrix.

Notification content is sensitive data. It appears only in authenticated (Bearer token)
MCP responses. It is never written to any log.

## Client integration

### OpenCode example

```jsonc
{
  "mcp": {
    "android-mcp": {
      "type": "remote",
      "url": "http://127.0.0.1:18081/mcp",   // or mapped through adb forward
      "headers": { "Authorization": "Bearer <token from the app>" }
    }
  }
}
```

### Generic clients

**Any MCP client**: URL `http://<host>:8080/mcp` (localhost) or
`https://<ip>:8443/mcp` (LAN, see the TLS section above). HTTP header
`Authorization: Bearer <token>`.

**Quick command line** (for development, see `scripts/`):

```bash
python3 scripts/mcp.py tools/list
python3 scripts/mcp.py snap               # compact snapshot view (scripts/snap.py is richer)
python3 scripts/mcp.py tap 672 439
python3 scripts/mcp.py press home
```

## Development

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
```

- [Contribution guide](CONTRIBUTING.md) · [Security reports](SECURITY.md) · [Changelog](CHANGELOG.md)
- [Conventions and version constraints](AGENTS.md) · [Architecture](docs/ARCHITECTURE.md)
- [Historical designs](docs/superpowers/specs/) and [implementation plans](docs/superpowers/plans/) describe earlier decisions. Do not use them as installation instructions.

Each MCP tool has a document in `docs/tools/<tool-name>.md` (template: `docs/tools/SAMPLE.md`).
The permission classification is in [docs/PERMISSIONS.md](docs/PERMISSIONS.md). All of
these are in Simplified Chinese.

## Known limitations

- The LAN TLS certificate is self-signed. Clients must trust it by fingerprint on first
  use (TOFU). Uninstalling and reinstalling the app regenerates the certificate and
  changes the fingerprint.
- MCP sessions have no TTL. A server restart (bind address change or process restart)
  invalidates old sessions. Clients should rebuild the initialize call automatically.
- Packet capture needs root or VpnService (not implemented).
- File tools are limited to the three-path whitelist (`/sdcard/`,
  `/storage/emulated/0/`, `/data/local/tmp/`). The app's private directory is not
  reachable.
- The app does not declare `PACKAGE_USAGE_STATS`. System settings might not list the app for usage access.
  Without this access, `get_network_usage` tries Shizuku and returns `granted=false`. Statistics can be empty.
- Notification tools need notification access. On Android 13+ the grant can be blocked
  by restricted settings. On Android 15+ sensitive notifications are masked on the NLS
  side. The Shizuku fallback channel can read the full text (see above).
- Shizuku must be restarted after each phone reboot (wireless debugging mode). The
  Shizuku uiautomator briefly disrupts the a11y service (a system behavior).
- Debug mode with no-token endpoints and a LAN bind exposes the endpoints without
  credentials. The app warns in red, and the mode is off by default.

## License

[NCRL-1.0](LICENSE) · [Third-party notices](NOTICE)
