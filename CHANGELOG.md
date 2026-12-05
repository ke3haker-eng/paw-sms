# Changelog

## [1.0.0] - 2026-12-05

### Added
- Native Android app (Kotlin, Jetpack Compose, Material 3, Room, WorkManager, Hilt, `SmsManager`, Dual-SIM `SubscriptionManager`, `libphonenumber`).
- Local HTTP/1.1 + WebSocket bridge with 6-digit PIN pairing, SHA-256 hashed Bearer tokens in Android Keystore, CORS + Private Network Access headers, and embedded PWA static hosting.
- Progressive Web App dashboard (`manifest.json`, `service-worker.js`, IndexedDB) with Arabic RTL default, English LTR, Light/Dark themes, CSV/TXT/bulk paste import, GSM-7/UCS-2 segmentation, personalization, live progress, delivery logs, and CSV/JSON/bundle export.
- GitHub Actions CI workflows for Web unit tests, Android unit tests/APK build, and GitHub Pages deployment.
