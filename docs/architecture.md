# PAW Architecture

## System Overview

PAW splits responsibilities cleanly between two applications:

1. **PAW Android App (`/android`) — Authoritative SMS Engine & Local Bridge**
   - **Clean Architecture + MVVM**:
     - `domain`: Pure Kotlin models (`Campaign`, `Recipient`, `MessagePart`, `CampaignStatus`, `RecipientStatus`) and deterministic utilities (`SmsSegmentCalculator`, `MessagePersonalizer`, `PhoneNormalizer`, `CsvParser`).
     - `data`: Room database (`PawDatabase`), DAOs, repositories (`CampaignRepository`, `RecipientRepository`), and Android Keystore-backed `TokenStorage` (stores only SHA-256 hashes of Bearer tokens).
     - `sms`: `SimManagerHelper`, `SmsSender`, `SmsSentReceiver`, `SmsDeliveryReceiver`, `CampaignWorker` (WorkManager Foreground Service), and `CampaignController`.
     - `bridge`: `LocalBridgeServer` (HTTP/1.1 + RFC 6455 WebSocket + static PWA asset server), `NetworkAddressHelper`, `BridgeEventBus`, and `BridgeService`.
     - `ui`: Jetpack Compose + Material 3 UI (`MainActivity`, `MainViewModel`, `PawTheme`).

2. **PAW Web Dashboard (`/web`) — PWA Control Plane**
   - Zero-build Vanilla JS ES Modules, HTML5, CSS3, `manifest.json`, and `service-worker.js`.
   - IndexedDB (`PawDatabase` in `web/js/storage/db.js`) stores local recipients, templates, and synchronized campaign snapshots deduplicated by `clientRequestId`.
   - Never pretends to send SMS directly; all actual SMS transmissions occur exclusively inside Android `CampaignWorker` -> `SmsSender`.

## Campaign & Recipient State Machines

- **Campaign Statuses**: `DRAFT`, `READY`, `QUEUED`, `RUNNING`, `PAUSED`, `CANCELLING`, `CANCELLED`, `COMPLETED`, `COMPLETED_WITH_ERRORS`, `FAILED`.
- **Recipient Statuses**: `PENDING`, `SENDING`, `SENT`, `DELIVERED`, `FAILED`, `CANCELLED`, `UNKNOWN`.
- **Uncertain Submission Rule**: If `CampaignWorker` is killed by the OS while a recipient is in `SENDING`, on recovery it transitions that recipient to `UNKNOWN`—never `PENDING`—so an uncertain SMS is never automatically resent.
- **Carrier Status Distinction**: `SENT` means the carrier accepted the SMS PDU (`sentIntent` = `RESULT_OK`). `DELIVERED` is recorded only when `deliveryIntent` reports handset delivery (`RESULT_OK`).

## Optional Remote Relay Mode (Future Extension)

Local mode is 100% self-contained and requires no remote server. If you later wish to control your Android device from outside your Wi-Fi network:

- **Web Transport**: Implement a `RemoteRelayTransport` matching `LocalBridgeClient`'s interface (`request`, `connectWebSocket`, `onUpdate`) in `web/js/bridge/`.
- **Android Transport**: Add an outbound WebSocket client service on Android that connects to a self-hosted relay (e.g., Node.js, Deno, or Cloudflare Workers) using end-to-end encrypted payloads (X25519 + AES-GCM) so the relay never sees recipient phone numbers or message bodies.
- **Free Cloud Limitations**: Free-tier relays (such as Cloudflare Workers Free or Render Free) impose WebSocket connection duration limits, cold starts, and daily request quotas. Local-network mode remains unaffected and requires no cloud service.
