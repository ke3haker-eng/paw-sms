# Local Connection & Browser Security Guide

## Why HTTPS GitHub Pages Cannot Directly Call `http://192.168.x.x`

Modern browsers enforce two strict security boundaries:
1. **Mixed Content**: An `https://` page (such as GitHub Pages) is blocked from making `fetch()` or `ws://` requests to a plain `http://` LAN IP address (`http://192.168.1.x:8765`).
2. **Private Network Access (PNA)**: Chrome/Edge require explicit `Access-Control-Allow-Private-Network: true` preflight headers for requests from public origins to private networks.

PAW never asks you to disable browser security flags. Instead, it supports **three clean, standards-compliant connection methods**:

### Method 1: Android-Hosted Local Dashboard (Recommended for Wi-Fi)
1. Connect your computer/tablet and Android phone to the **same trusted Wi-Fi network**.
2. Open the **Bridge** tab in PAW Android, tap **Start Bridge**, and tap **Generate PIN**.
3. Open the displayed URL (e.g., `http://192.168.1.42:8765/`) in your browser.
4. Because the Android app serves the `/web` PWA directly from the same `http://` origin, there is **no Mixed Content**, **no CORS block**, and **live WebSocket updates work out of the box**.

### Method 2: GitHub Pages HTTPS + USB ADB Tunnel
1. Enable USB Debugging on your Android phone and connect via USB.
2. Run:
   ```bash
   adb forward tcp:8765 tcp:8765
   ```
3. Open the GitHub Pages dashboard (`https://<user>.github.io/paw/`), go to **Device Connection**, enter `http://127.0.0.1:8765`, enter the 6-digit PIN, and tap **Connect & Pair**.
4. Browsers treat `127.0.0.1` / `localhost` as a potentially trustworthy origin, and PAW's bridge responds with full CORS + `Access-Control-Allow-Private-Network: true` headers.

### Method 3: Offline / Restricted-Network `.paw.json` Transfer
1. Prepare your recipients and personalized message in the GitHub Pages PWA.
2. Click **Export .paw.json Transfer File**.
3. Copy the `.paw.json` file to your Android phone and tap **Import .paw.json** in the **Campaigns** tab.
4. Confirm the campaign on your phone to start sending.
