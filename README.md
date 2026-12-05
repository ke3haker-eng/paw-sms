# PAW — Personal Android SMS Campaign System

**PAW** is an open-source, privacy-first SMS campaign platform combining a native **Android** application (sending real SMS via your device's SIM card) with a responsive **Progressive Web App (PWA)** dashboard—free to self-host with zero mandatory backends or subscriptions.

## Features

- **Native Android SMS Engine**: Kotlin, Jetpack Compose, Material 3, MVVM + Clean Architecture, Room, WorkManager, Hilt, `SmsManager`, `SubscriptionManager` (Dual SIM), `libphonenumber`, Min SDK 26.
- **Responsive Web Dashboard (PWA)**: HTML5, CSS3, Vanilla JS ES Modules, IndexedDB, offline-capable `service-worker.js`, GitHub Pages compatible.
- **Arabic Default (RTL) & English (LTR)**: Full bidirectional UI, Dark and Light themes.
- **Local-Network Bridge**: Embedded HTTP/1.1 + WebSocket server on Android with 6-digit pairing PIN, 256-bit Bearer token (SHA-256 hashed in Android Keystore), request size limits, and local-only LAN binding.
- **Browser Security Aware**: Handles Mixed Content, CORS, and Private Network Access (PNA) cleanly via Android-hosted same-origin dashboard, USB ADB `127.0.0.1` tunnel, or `.paw.json` offline transfer bundles.
- **Safety & Reliability**: Explicit device confirmation before sending, WorkManager recovery, per-part `sentIntent` and `deliveryIntent` tracking, and strict `UNKNOWN` state handling so uncertain submissions are never automatically resent.

## Repository Structure

```text
/android           # Native Android app (Kotlin, Compose, Room, WorkManager, Hilt)
/web               # Progressive Web App dashboard (Vanilla JS ES Modules, IndexedDB)
/docs              # Architecture, local connection, build, deploy & troubleshooting guides
/.github/workflows # CI tests & GitHub Pages deployment
```

## Quick Start

1. **Android**: Build and install `/android` on your phone (see [docs/android-build.md](docs/android-build.md)).
2. **Bridge**: Open the **Bridge** tab in the PAW Android app, tap **Start Bridge**, and tap **Generate PIN**.
3. **Dashboard**: Open the displayed local URL (`http://<phone-ip>:8765/`) in your desktop or mobile browser on the same Wi-Fi, enter the 6-digit PIN, and start managing recipients and campaigns.

## Documentation

- [Architecture & Optional Remote Relay](docs/architecture.md)
- [Local Connection & Browser Security Guide](docs/local-connection.md)
- [Android Build Instructions](docs/android-build.md)
- [GitHub Pages Deployment](docs/github-pages.md)
- [Troubleshooting Guide](docs/troubleshooting.md)
- [Privacy Policy](PRIVACY.md)
- [Contributing](CONTRIBUTING.md)
- [Changelog](CHANGELOG.md)

## License

MIT License — see [LICENSE](LICENSE).
