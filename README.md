# YouSeries (Android)

Native Android (Kotlin + Jetpack Compose) wrapper for **https://www.tamasha.qd.je/** with Instagram-style edge-to-edge UI, OneSignal v5 push notifications, direct Android Photo Picker uploads, real file downloads, and offline handling.

## Key Features
- **Edge-to-edge native polish:** Dynamic status/navigation bar color matching the live site theme, disabled pinch zoom and tap-highlight flashes, hidden scrollbars, and disabled copy popup on non-editable text.
- **Push notifications & deep links:** OneSignal Android SDK v5 (`5.1.38`) bridged to `window.median.onesignal` with HTTPS-only deep-link validation.
- **Media uploads & voice notes:** Direct Android Photo Picker (`PickVisualMedia`), camera capture, and WebView microphone capture (`RECORD_AUDIO`).
- **Downloads:** Real `DownloadManager` integration plus `blob:`/`data:` support with pre-decode size enforcement.
- **Security:** `usesCleartextTraffic="false"`, `allowBackup="false"` with explicit WebView backup exclusions, and per-WebView main-frame closure tokens protecting all `@JavascriptInterface` bridges against subframe abuse.

## Build Commands
- Debug APK: `./gradlew :app:assembleDebug`
- Unit & Robolectric tests: `./gradlew :app:testDebugUnitTest`
- Release APK: `./gradlew :app:assembleRelease`

## Signing & Updates
- Debug/CI builds reuse the fixed `debug.keystore.base64` (decoded into `debug.keystore` in GitHub Actions) so updates install cleanly without signature mismatch.
- Release builds use environment variables:
  - `KEYSTORE_PATH` (path to release `.jks`)
  - `STORE_PASSWORD`
  - `KEY_PASSWORD`
