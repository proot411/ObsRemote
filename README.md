# OBS Remote (Android)

A remote control for **OBS Studio** that mirrors the OBS desktop UI on your phone:
preview, scenes, sources, audio mixer, controls and a live status bar.

## Screenshots

**Phone** — connect & saved systems, live dashboard (NDI preview), mixer with source picker:

| Connect | Dashboard | Mixer |
|---|---|---|
| ![Connect](docs/phone-connect.png) | ![Dashboard](docs/phone-dashboard.png) | ![Mixer](docs/phone-mixer.png) |

**Tablet / landscape** — side-by-side layout (≥760 dp wide), preview + sources + mixer on the
left, scenes + controls on the right:

| 7" | 8" |
|---|---|
| ![7 inch](docs/tablet-7in.png) | ![8 inch](docs/tablet-8in.png) |

| 9.7" | 11" |
|---|---|
| ![9.7 inch](docs/tablet-9.7in.png) | ![11 inch](docs/tablet-11in.png) |

Built with **Kotlin + Jetpack Compose**, speaking the **obs-websocket v5** protocol
(built into OBS 28+). Two preview engines are supported:

| Mode | How it works | Latency | Requirements |
|---|---|---|---|
| **Screenshot polling** (default) | `GetSourceScreenshot` polled at 1–10 fps | ~0.5 s | Nothing — works out of the box |
| **NDI** | obs-ndi plugin → NDI SDK receiver → JNI/GL-free BGRA copy | near real-time | NDI build (see below) + obs-ndi plugin on the PC |
| **Off** | no video | – | – |

## Features

- **Preview** — program output, mode switcher, save-screenshot button (→ `Pictures/OBSRemote`)
- **Scenes** — switch (preview scene in Studio Mode), add, rename, delete, PGM/PREVIEW badges
- **Sources** — visibility 👁 / lock 🔒 toggles, add source (kind picker + search), reorder, remove,
  **properties editor** (generic settings form) and **filters tab** (add/enable/disable/remove/edit)
- **Audio mixer** — vertical faders, live stereo meters with peak hold, dB readout, mute, monitor toggle
- **Controls** — streaming, recording (+ pause/resume/stop), replay buffer (+ save), virtual camera,
  Studio Mode with transition picker, duration ±100 ms and **TAKE**
- **Status bar** — REC/LIVE timers (tick live), CPU %, FPS, free disk space
- **Alerts** — notifications when recording/stream stops, connection lost/restored (foreground service)
- **Widget** — home-screen widget with status + record/stream toggles
- **Quick Settings tile** — one-tap record toggle
- **Settings** — preview mode/rate/quality, keep-screen-on, output alerts, profiles, connection info
- Auto-reconnect with backoff, multiple saved connection profiles (host/port/password)

## Building

```bash
./gradlew :app:assembleDebug        # APK at app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest    # protocol/auth/mock-server tests
./gradlew :app:assembleRelease      # signed release (configure signing first)
```

Requires JDK 17 and the Android SDK (compileSdk 35, minSdk 26).

### Enabling the NDI preview (optional)

The default build uses screenshot polling only. For the real-time NDI preview:

1. Download the **NDI SDK for Android** from ndi.tv (free, registration required).
2. Extract it so you have `<sdk>/include/Processing.NDI.Lib.h` and
   `<sdk>/lib/android-arm64/libndi.so` (etc.).
3. Add to `~/.gradle/gradle.properties`:
   ```properties
   ndi.sdk.dir=/path/to/ndi-sdk
   ```
4. Rebuild. The Settings dialog will show “Build: full”.

On the PC, install the **obs-ndi** plugin and enable NDI output
(Tools → NDI Output settings, or Settings → General → NDI).

> The NDI SDK has its own license terms — review them before distributing an APK.

## PC setup

1. OBS Studio **28+**: *Tools → WebSocket Server Settings* → **Enable WebSocket server**,
   port `4455`, set a password (or leave blank).
2. Phone and PC on the same network. For outside-your-LAN control run **Tailscale** (or any VPN)
   on both devices and use the Tailscale IP.
3. In the app: enter host/port/password → **Connect**.

## Architecture

```
ui/          Compose screens & panels (OBS Yami-dark theme)
data/        ObsRepository (state + control API), obs-websocket client, DataStore settings
preview/     ScreenshotPreviewEngine (in repository), NdiPreviewEngine (JNI, optional)
service/     Foreground service: persistent notification, alerts, widget updates
widget/      Glance home-screen widget
tile/        Quick Settings tile (record toggle)
cpp/         NDI bridge (only compiled when ndi.sdk.dir is set)
```

- `ObsWebSocket` — Hello/Identify handshake (SHA-256 challenge auth), requestId→response
  correlation, event stream.
- `ObsRepository` — single `StateFlow<ObsState>`; applies events, polls stats/status every 3–5 s,
  anchors output timers so the UI ticks smoothly between polls.
- All JSON parsing lives in `Protocol.kt` as pure functions (unit-tested against field names
  verified from the obs-websocket source).

## Notes & limits

- OBS's own Settings dialog cannot be opened remotely; the app's Settings covers what the
  protocol exposes (profiles, video settings are partially available via requests).
- Passwords are stored in plain DataStore preferences (app sandbox); don't export them.
- Meters are throttled to ~10 Hz to keep the UI smooth; screenshot polling adds PC load
  proportionally to the chosen rate (1–10 fps).
- Scene item reorder assumes index 0 = bottom layer (standard OBS ordering).
