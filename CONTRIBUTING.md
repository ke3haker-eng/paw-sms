# Contributing to PAW

Contributions are welcome! Please follow these guidelines:

1. **Fork & Branch**: Create a feature branch from `main`.
2. **Code Style**:
   - Android: Official Kotlin code style (`kotlin.code.style=official`), Clean Architecture boundaries (`domain`, `data`, `sms`, `bridge`, `ui`).
   - Web: Vanilla ES Modules with no build-step dependencies.
3. **Testing**:
   - Run `npm test` inside `/web` before submitting a PR.
   - Run `gradle testDebugUnitTest` inside `/android` before submitting a PR.
   - Never send real SMS messages in automated tests.
4. **Security & Privacy**: Never introduce analytics, tracking, hardcoded secrets, or mandatory cloud dependencies.
