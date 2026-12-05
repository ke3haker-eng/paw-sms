# Privacy Policy — PAW SMS Campaign System

PAW is built around strict local-first privacy:

1. **No Mandatory Backend**: PAW operates 100% locally between your browser and your Android phone on your trusted Wi-Fi or USB connection.
2. **No Analytics, Ads, or Tracking**: Neither the Android app nor the Web dashboard contains analytics SDKs, crash telemetry uploaders, ad networks, or tracking pixels.
3. **Local Data Storage**:
   - **Android**: Recipients, campaigns, message parts, templates, and delivery logs are stored locally in Room (`paw_database.db`). Pairing tokens are hashed with SHA-256 and stored in `EncryptedSharedPreferences` backed by the Android Keystore.
   - **Web Dashboard**: Recipients, templates, and synchronized campaign history are stored locally in your browser's IndexedDB.
4. **Network Permissions**:
   - The Android app declares `android.permission.INTERNET`, `ACCESS_NETWORK_STATE`, and `ACCESS_WIFI_STATE` **solely** because Android OS requires `INTERNET` to bind a local `ServerSocket` on your Wi-Fi LAN interface. PAW never initiates outbound internet connections.
5. **Carrier SMS Charges**:
   - SMS messages are transmitted through your mobile carrier using your SIM card. Standard carrier SMS rates and limits apply.
