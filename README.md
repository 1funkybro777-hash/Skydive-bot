# Skydive

Skydive is a native Android computer-use agent. It watches the screen in real time, talks with the user by voice or text, and operates the UI through an accessibility service. The user can switch between **xAI Grok** and **Google Gemini** at any time.

This is an Android app (Kotlin, Jetpack Compose, Material 3). It is not a web app.

## Features

- Dual providers: Grok vision + tool calling, Grok realtime voice with Android speech fallback, and Gemini Live WebSocket with audio plus screen frames.
- Per-provider API key, model name, and HTTPS base URL override, stored in `EncryptedSharedPreferences`. Keys are never hardcoded.
- `MediaProjection` foreground service (`SkydiveAgentService`) with a persistent notification and Stop action.
- Downscaled JPEG frames from `VirtualDisplay` + `ImageReader`, with configurable FPS.
- `SkydiveAccessibilityService` tools: `tap`, `long_press`, `swipe`, `scroll`, `type_text`, `global_action`, `open_app`, `circle_highlight`, `get_ui_tree`.
- Coordinates are normalized `0..1000` and mapped to the current screen size.
- Draggable overlay HUD with Idle / Listening / Thinking / Acting / Paused state, Start-adjacent Pause/Stop controls, voice/text toggle, tap annotations, and an always-visible emergency STOP.
- In-app review agent (`SkydiveReviewAgent`), enabled by default:
  - Pre-action safety review asks for overlay confirmation before risky actions such as payments, purchases, account deletion, sending messages, or sensitive setting changes.
  - Post-action verification checks the next frame, detects stuck loops, and returns corrective guidance.
  - Verdicts (`Approved`, `Needs Confirmation`, `Retry`, `Loop Detected`) appear on the HUD and in the session log.
- Step-by-step permission onboarding, including the sideload “Allow restricted settings” tip and a reminder to end active phone calls before enabling Accessibility.

## Architecture

| Area | Main types |
| --- | --- |
| UI | `MainActivity`, onboarding, home, settings, session log |
| Session | `SkydiveAgentService`, `AgentSessionController` |
| Capture | `ScreenCaptureSession`, `FrameEncoder` |
| Control | `SkydiveAccessibilityService`, `ToolExecutor` |
| Overlay | `OverlayController`, `OverlayHud` |
| Providers | `GrokClient`, `GrokRealtimeVoice`, `GeminiLiveClient` |
| Review | `SkydiveReviewAgent`, `SafetyClassifier`, `LoopDetector` |
| Secrets | `SecureSettingsStore` |

The agent loop captures a frame, asks the selected provider for the next tool calls, runs the review agent, executes approved actions, then verifies the updated screen.

## Requirements

- Android 8.0 (API 26) or newer. Target and compile SDK are 35.
- JDK 17 or newer.
- A Grok API key and/or a Gemini API key. The app does not ship with keys.

## Setup

1. Install the debug APK, or open the project in Android Studio and run the `app` configuration.
2. Complete the permission checklist:
   - Enable **Skydive UI Control** in Accessibility settings.
   - If the APK was sideloaded, open App info → overflow menu → **Allow restricted settings**, then enable the service. End any active phone call first.
   - Allow display over other apps.
   - Allow microphone.
   - Allow notifications on Android 13+.
3. Open Settings, choose Grok or Gemini, paste the API key, optionally override the model or base URL, then tap **Save and test**.
4. Return to Home, optionally type a first instruction, and tap **Start session**. Android will ask for screen capture permission.

### API configuration

| Provider | Default model | Default base URL |
| --- | --- | --- |
| Grok | `grok-4.7` | `https://api.x.ai/v1` |
| Grok voice | `grok-voice-latest` | derived from the Grok base URL |
| Gemini Live | `gemini-live-1` | `https://generativelanguage.googleapis.com` |

Grok chat uses `POST {base}/chat/completions` with screenshot input and function tools. If realtime voice cannot connect, Skydive falls back to Android `SpeechRecognizer` and text-to-speech.

Gemini Live connects to the `BidiGenerateContent` WebSocket, streams 16 kHz PCM audio and JPEG frames, and executes function calls locally.

Create keys from the provider consoles. Do not commit keys. `local.properties` and encrypted preference files stay off git.

## Build

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions workflow `.github/workflows/android-build.yml` builds the debug APK, runs unit tests and Android Lint, and uploads the APK plus lint report.

## Safety

Skydive can tap and type in other apps. The review agent is on by default and blocks risky actions until the user confirms them on the overlay. The overlay STOP button and the notification Stop action end the session, release screen capture, and remove overlays.

Use this app only on a device you own or are authorized to control.
