# Roman Urdu Screen Translator (Android)

A native Android app built with **Kotlin + Jetpack Compose (Material 3)** that places a persistent floating bubble over any app. Tap the bubble to capture the current screen, detect visible text on-device with **ML Kit Text Recognition v2**, and overlay pure **Roman Urdu** translations directly over the original text.

## Core Features
- **Floating Bubble Overlay (`WindowManager` + `ComposeView`)**: Draggable, snaps to left/right edges, persists position across restarts.
- **Tap to Translate**: Captures the live screen via `MediaProjection` (`createScreenCaptureIntent()`), runs ML Kit OCR, and displays Roman Urdu translations over detected text bounding boxes (with a floating result card fallback).
- **Tap Again to Clear**: Clears active overlays immediately for the next capture.
- **Long-Press Quick Menu**: Shows **Translate Screen** and **Clear Overlay**.
- **Android 14+ Compliant**: `foregroundServiceType="mediaProjection"`, `MediaProjection.Callback`, rotation handling, and clean view teardown in `onDestroy()`.

## Setup in Android Studio
1. Sync/pull this repository from GitHub and open the root directory in **Android Studio**.
2. **Option A (Firebase AI Logic - Recommended):** Download `google-services.json` from your Firebase project (with Firebase AI Logic enabled) and place it in `app/google-services.json`. Gradle applies the Google Services plugin automatically when that file is present.
3. **Option B (Gemini API Key Fallback):** Build and run directly without `google-services.json`, then open **Settings** inside the app to enter your Gemini API key.
4. Build and install on Android 8.0+ (API 26+).
