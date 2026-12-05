# Troubleshooting Guide

## 1. Browser blocks connection from GitHub Pages (`Mixed Content` or `Failed to fetch`)
- **Cause**: Browsers block `https://` pages from calling `http://192.168.x.x:8765`.
- **Fix**: Open `http://<phone-ip>:8765/` directly (served by the Android app), or use `adb forward tcp:8765 tcp:8765` and connect to `http://127.0.0.1:8765`.

## 2. Pairing returns `403 Invalid or expired pairing PIN` or `429 Too many attempts`
- **Cause**: PINs expire after 5 minutes, and 5 failed attempts lock pairing until a new PIN is generated.
- **Fix**: Tap **Generate PIN** on the Android **Bridge** tab to reset the rate limiter and issue a fresh 6-digit PIN.

## 3. Campaign stops or pauses with `Selected SIM is unavailable` or `SEND_SMS permission missing`
- **Fix**: Ensure the SIM card is inserted and active in **Settings → Select SIM Card**, and grant `SEND_SMS` + `READ_PHONE_STATE` permissions.

## 4. Recipients marked as `UNKNOWN`
- **Cause**: Android killed or restarted the background worker while an SMS submission was in-flight (`SENDING`) before the carrier returned `sentIntent`.
- **Behavior**: PAW intentionally marks these as `UNKNOWN` and **never** auto-resends them to prevent duplicate billing or duplicate messages to recipients.

## 5. Carrier Rate-Limit Errors (`RESULT_ERROR_LIMIT_EXCEEDED`)
- **Fix**: Increase the **Delay Between SMS (ms)** (e.g., `3000–5000 ms`) and lower the **Batch Size** (e.g., `5–10`) in the Composer.
