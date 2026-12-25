---
name: review
description: Continuously review Skydive Android changes against lifecycle safety, secret handling, Compose state, and the 10/10 quality rubric.
---

# Skydive Android review

Use this skill when reviewing any change to the Skydive Android app. Read the diff, the affected services, and the unit tests. Do not approve a change that weakens screen-capture cleanup, accessibility stability, or API key handling.

## Android review criteria

### MediaProjection and foreground service

- `SkydiveAgentService` must call `startForeground` with `mediaProjection|microphone` before `getMediaProjection`.
- The manifest must declare `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `FOREGROUND_SERVICE_MICROPHONE`, and `android:foregroundServiceType="mediaProjection|microphone"`.
- The session notification must stay ongoing and expose a Stop action.
- `MediaProjection.Callback.onStop` must release the virtual display, `ImageReader`, and projection.
- Every `Image` from `ImageReader` must be closed in `finally`.
- Capture must stop when the user hits overlay STOP, notification Stop, or service destroy.

### Bitmap and memory safety

- Intermediate bitmaps created while encoding a frame must be recycled.
- Do not keep unbounded JPEG history. The capture session keeps only the latest frame.
- `ImageReader` max images stays small (2).
- AudioRecord, AudioTrack, speech recognizer, TTS, and WebSockets must be released on stop.

### AccessibilityService stability

- `SkydiveAccessibilityService` stores the live instance on connect and clears it on unbind/destroy.
- Gestures use `dispatchGesture` and resume the caller on complete, cancel, or timeout.
- Node walks recycle children they obtain.
- Tool failures return an error to the model instead of crashing the service.
- `type_text` writes into the focused editable node when one exists.

### Overlay cleanup

- HUD and annotation windows are removed in `hide()` and when the session stops.
- Overlay Compose views have a lifecycle owner that is destroyed with the window.
- The annotation layer is not touchable. The HUD remains draggable and always shows STOP.
- Risky actions pause on the overlay until the user confirms or denies.

### API key security

- Keys live only in `EncryptedSharedPreferences`.
- No API key, bearer token, or `key=` query value is hardcoded, logged, or committed.
- Log and error paths run through `SecretRedactor`.
- Base URL overrides must be `https://`.
- Settings UI masks stored keys and offers an explicit test action.

### Compose state safety

- UI reads session state from `StateFlow` collected as Compose state.
- Permission status refreshes on resume.
- Overlay confirmation state is cleared after the user answers or the session stops.
- Do not hold Activity contexts in the foreground service or overlay controller.

### Review agent

- `SkydiveReviewAgent` stays toggleable and enabled by default.
- Pre-action review flags payments, purchases, account deletion, outbound messages, and sensitive settings.
- Post-action review compares frame fingerprints, requests retry when the screen did not change, and detects repeat loops.
- Verdicts surface on the HUD and in the session log.

### Build and lint

Run and require a clean result:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

## 10/10 quality rubric

Score every area strictly out of 10. Do not stop while any category is below 10/10: identify every issue, fix it in code, re-run build/lint/tests, and re-review until every single category honestly scores **10/10**.

1. **Architecture & Code Quality** (clean Kotlin, no dead code, no swallowed exceptions, proper coroutine cancellation)
2. **Android Reliability & Lifecycle** (MediaProjection foreground service, bitmap recycling/memory safety, AccessibilityService stability, overlay cleanup)
3. **Dual AI Provider Integration** (Grok + Gemini clients, tool-calling loop, error/retry handling, API key storage)
4. **In-App Review Agent** (pre-action safety confirmation, post-action verification, loop detection)
5. **UI / UX & Permissions Onboarding** (Jetpack Compose Material 3 polish, clear permission checklist & error states)
6. **Build, Lint & Automated Tests** (`./gradlew assembleDebug`, `./gradlew testDebugUnitTest`, `./gradlew lintDebug` all passing cleanly)

A category scores 10 only when the current code satisfies the criteria above and the relevant Gradle command has just passed. Record what was found and fixed in each review pass.
