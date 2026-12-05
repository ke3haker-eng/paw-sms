/**
 * Checks whether a browser will block an HTTPS page (e.g. GitHub Pages) from
 * connecting to a local HTTP bridge URL due to Mixed Content restrictions.
 * Browsers treat http://127.0.0.1 and http://localhost as potentially trustworthy.
 */
export function isMixedContentBlocked(pageProtocol, targetUrl) {
  if (pageProtocol !== 'https:') return false;
  try {
    const parsed = new URL(targetUrl);
    if (parsed.protocol === 'https:') return false;
    const host = parsed.hostname.toLowerCase();
    const isLoopback = host === '127.0.0.1' || host === 'localhost' || host === '[::1]';
    return !isLoopback;
  } catch {
    return false;
  }
}

export function buildTransferBundle({
  clientRequestId,
  name,
  messageTemplate,
  batchSize = 10,
  delayMs = 2000,
  simSubscriptionId = -1,
  recipients = []
}) {
  return {
    format: 'paw-campaign-v1',
    exportedAt: Date.now(),
    clientRequestId,
    campaignName: name,
    messageTemplate,
    batchSize: Number(batchSize) || 10,
    delayMs: Number(delayMs) || 2000,
    simSubscriptionId: Number(simSubscriptionId) || -1,
    recipients: recipients.map((r) => ({
      name: r.name || '',
      phone: r.normalizedPhone || r.rawPhone || r.phone,
      group: r.groupName || r.group || 'Default',
      customFields: r.customFields || {}
    }))
  };
}

/**
 * Local-network BridgeTransport implementation.
 * Can be swapped or extended with an optional RemoteRelayTransport later.
 */
export class LocalBridgeClient {
  constructor() {
    this.baseUrl = '';
    this.token = '';
    this.ws = null;
    this.connected = false;
    this.lastError = null;
    this.deviceStatus = null;
    this.listeners = new Set();
    this.reconnectTimer = null;
  }

  onUpdate(fn) {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  emit(event) {
    for (const fn of this.listeners) {
      try {
        fn(event);
      } catch {
        // ignore subscriber errors
      }
    }
  }

  configure(baseUrl, token = '') {
    this.baseUrl = String(baseUrl || '').replace(/\/+$/, '');
    this.token = token || '';
  }

  async request(path, options = {}) {
    if (!this.baseUrl) {
      throw new Error('Bridge URL is not configured');
    }
    const pageProtocol = typeof window !== 'undefined' ? window.location.protocol : 'http:';
    if (isMixedContentBlocked(pageProtocol, this.baseUrl)) {
      const err = new Error(
        'Blocked by browser Mixed Content policy: HTTPS page cannot call non-loopback HTTP LAN IP. Open the Android-hosted dashboard or use adb forward tcp:8765 tcp:8765 with http://127.0.0.1:8765.'
      );
      this.lastError = err.message;
      throw err;
    }

    const headers = {
      'Content-Type': 'application/json',
      ...(options.headers || {})
    };
    if (this.token) {
      headers.Authorization = `Bearer ${this.token}`;
    }

    const res = await fetch(`${this.baseUrl}${path}`, {
      ...options,
      headers
    });

    const text = await res.text();
    let data = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = { raw: text };
    }

    if (!res.ok) {
      const msg = (data && (data.error || data.message)) || `HTTP ${res.status}`;
      this.lastError = msg;
      throw new Error(msg);
    }

    this.lastError = null;
    return data;
  }

  async checkHealth() {
    return this.request('/api/v1/health', { method: 'GET' });
  }

  async pair(pin, clientName = 'PAW Web Dashboard') {
    const res = await this.request('/api/v1/pair', {
      method: 'POST',
      body: JSON.stringify({ pin: String(pin).trim(), clientName })
    });
    this.token = res.token;
    await this.refreshStatus();
    this.connectWebSocket();
    return res;
  }

  async refreshStatus() {
    const status = await this.request('/api/v1/status', { method: 'GET' });
    this.deviceStatus = status;
    this.connected = true;
    this.emit({ type: 'status', status });
    return status;
  }

  async listCampaigns() {
    return this.request('/api/v1/campaigns', { method: 'GET' });
  }

  async getCampaignDetail(id) {
    return this.request(`/api/v1/campaigns/${encodeURIComponent(id)}`, { method: 'GET' });
  }

  async getCampaignLogs(id) {
    return this.request(`/api/v1/campaigns/${encodeURIComponent(id)}/logs`, { method: 'GET' });
  }

  async submitCampaign(payload) {
    return this.request('/api/v1/campaigns', {
      method: 'POST',
      body: JSON.stringify(payload)
    });
  }

  async pauseCampaign(id) {
    return this.request(`/api/v1/campaigns/${encodeURIComponent(id)}/pause`, { method: 'POST' });
  }

  async resumeCampaign(id) {
    return this.request(`/api/v1/campaigns/${encodeURIComponent(id)}/resume`, { method: 'POST' });
  }

  async cancelCampaign(id) {
    return this.request(`/api/v1/campaigns/${encodeURIComponent(id)}/cancel`, { method: 'POST' });
  }

  async retryFailed(id) {
    return this.request(`/api/v1/campaigns/${encodeURIComponent(id)}/retry`, { method: 'POST' });
  }

  connectWebSocket() {
    if (typeof WebSocket === 'undefined' || !this.baseUrl || !this.token) return;
    this.disconnectWebSocket();

    const wsUrl = this.baseUrl.replace(/^http/, 'ws') + `/ws?token=${encodeURIComponent(this.token)}`;
    try {
      this.ws = new WebSocket(wsUrl);
      this.ws.onopen = () => {
        this.connected = true;
        this.lastError = null;
        this.emit({ type: 'ws_open' });
      };
      this.ws.onmessage = (evt) => {
        try {
          const msg = JSON.parse(evt.data);
          this.emit({ type: 'ws_event', event: msg });
        } catch {
          // ignore malformed ws frame
        }
      };
      this.ws.onerror = () => {
        this.lastError = 'WebSocket connection error';
        this.emit({ type: 'ws_error', error: this.lastError });
      };
      this.ws.onclose = () => {
        this.connected = false;
        this.emit({ type: 'ws_close' });
        if (this.token && this.baseUrl) {
          this.reconnectTimer = setTimeout(() => this.connectWebSocket(), 4000);
        }
      };
    } catch (e) {
      this.lastError = e.message;
    }
  }

  disconnectWebSocket() {
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.ws) {
      try {
        this.ws.close();
      } catch {
        // ignore
      }
      this.ws = null;
    }
    this.connected = false;
  }
}

export const bridgeClient = new LocalBridgeClient();
