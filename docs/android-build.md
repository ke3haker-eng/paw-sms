# Android Build Instructions

## Prerequisites
- **Android Studio** Ladybug (2024.2+) or Hedgehog+ with Android SDK 35
- **JDK 17**
- Minimum Android device version: **Android 8.0 (API 26)**

## Build Steps

1. Sync the `/web` assets into Android's `assets/web/` directory if you modified `/web`:
   ```bash
   mkdir -p android/app/src/main/assets/web
   cp -r web/* android/app/src/main/assets/web/
   ```
2. Open `/android` in Android Studio, or build from the command line:
   ```bash
   cd android
   gradle testDebugUnitTest
   gradle assembleDebug
   ```
3. Install the generated APK from `android/app/build/outputs/apk/debug/app-debug.apk` onto your device:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
4. Grant runtime permissions (`SEND_SMS`, `READ_PHONE_STATE`, `READ_CONTACTS`, `POST_NOTIFICATIONS`) in the **Settings** tab of the app.
