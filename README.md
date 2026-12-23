# SkyDive Phone (Android)

An open-source, clean-room **Skydive-style voice & screen assistant for Android**, built with Kotlin, Jetpack Compose, Android `AccessibilityService`, `SYSTEM_ALERT_WINDOW`, and the official **Google Gemini Live API** (`BidiGenerateContent`).

## Key Features Matching Skydive
- **Floating top-center capsule pill** — draggable to any corner, collapses cleanly, with animated live waveform bars.
- **Voice + mid-session text steering** — stream 16 kHz PCM voice to Gemini Live (24 kHz PCM replies with barge-in interrupt), or expand the pill and type at any time.
- **Click-through screen ink overlay** — animated pearl cursor with tap ripples, glowing circles, rounded boxes, arrows, freehand strokes, and customizable floating notes (`×` chips to remove any drawing or clear all).
- **Real phone control** — `tap`, `long_press`, `swipe`, `scroll`, `type_text`, `press_back`, `press_home`, `press_recents`, `launch_app`, and `read_screen_elements` via Android `AccessibilityService` (normalized `0..1000` grid).
- **Live screen streaming** — change-gated, downscaled JPEG frames (~0.5–2.0 FPS) via `AccessibilityService.takeScreenshot()` (Android 11+).
- **Safety stack** — password fields are strictly refused; `Guide only` mode forbids taps/types; `Ask & Act` pauses with an inline **Allow once / Deny** card before sending, deleting, calling, or paying.
- **Emergency Stop** — single tap **■** stops the current task; **double-tap ■** within 1 second closes the entire session (mobile equivalent of double-Esc).
- **Action speed** — `Deliberate`, `Balanced`, or `Fast` cursor/tap pacing.
- **Offline Demo Mode** — test the exact pill, waveform, pearl cursor, drawings, notes, and safety confirmation card with **zero API key**.
- **Quick Settings Tile** — summon/hide SkyDive from any app.
- **Android Keystore encryption** — your Gemini API key (or ephemeral token) is encrypted with AES-256-GCM on-device.

## Requirements to Build & Run
- **Phone:** Android 8.0+ (`minSdk 26`); **Android 11+ (API 30+)** recommended for live screenshots.
- **Permissions (granted on phone):**
  1. *Display over other apps* (floating pill + ink layer)
  2. *Accessibility → SkyDive Screen Control* (Android 13+ sideloaded APKs require: **Settings → Apps → SkyDive Phone → ⋮ → Allow restricted settings** first!)
  3. *Microphone* (optional, only for voice mode)
  4. *Notifications* (keeps the active session notification + Stop button visible)
- **AI Key:** Official Google Gemini API key from [Google AI Studio](https://aistudio.google.com/) (or an ephemeral token server). Paste it inside **Settings → Google Gemini Live API** — never hardcode it into source.

## Build from Source
```bash
export ANDROID_HOME=/opt/android-sdk
gradle assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

Install over USB/ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
*(Play Protect may warn about sideloaded APKs that declare `AccessibilityService` — that is normal for accessibility automation apps built outside Google Play.)*

## License & Credits
MIT License. See [NOTICE.md](NOTICE.md) for attributions to open-source repos and official docs.
