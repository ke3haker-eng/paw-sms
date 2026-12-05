const DB_NAME = 'paw_sms_db';
const DB_VERSION = 1;
const STORES = ['recipients', 'templates', 'campaigns', 'logs', 'settings'];

class MemoryStore {
  constructor() {
    this.data = Object.fromEntries(STORES.map((s) => [s, new Map()]));
  }
  async getAll(store) {
    return [...this.data[store].values()];
  }
  async get(store, key) {
    return this.data[store].get(key) ?? null;
  }
  async put(store, item) {
    const key = store === 'settings' ? item.key : item.id;
    this.data[store].set(key, item);
    return item;
  }
  async delete(store, key) {
    this.data[store].delete(key);
  }
  async clear(store) {
    this.data[store].clear();
  }
}

export class PawDatabase {
  constructor() {
    this.db = null;
    this.memory = typeof indexedDB === 'undefined' ? new MemoryStore() : null;
  }

  async open() {
    if (this.memory) return this.memory;
    if (this.db) return this.db;

    this.db = await new Promise((resolve, reject) => {
      const req = indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains('recipients')) {
          db.createObjectStore('recipients', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('templates')) {
          db.createObjectStore('templates', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('campaigns')) {
          db.createObjectStore('campaigns', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('logs')) {
          db.createObjectStore('logs', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('settings')) {
          db.createObjectStore('settings', { keyPath: 'key' });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
    return this.db;
  }

  async getAll(storeName) {
    if (this.memory) return this.memory.getAll(storeName);
    const db = await this.open();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, 'readonly');
      const req = tx.objectStore(storeName).getAll();
      req.onsuccess = () => resolve(req.result || []);
      req.onerror = () => reject(req.error);
    });
  }

  async get(storeName, key) {
    if (this.memory) return this.memory.get(storeName, key);
    const db = await this.open();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, 'readonly');
      const req = tx.objectStore(storeName).get(key);
      req.onsuccess = () => resolve(req.result ?? null);
      req.onerror = () => reject(req.error);
    });
  }

  async put(storeName, item) {
    if (this.memory) return this.memory.put(storeName, item);
    const db = await this.open();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, 'readwrite');
      const req = tx.objectStore(storeName).put(item);
      req.onsuccess = () => resolve(item);
      req.onerror = () => reject(req.error);
    });
  }

  async delete(storeName, key) {
    if (this.memory) return this.memory.delete(storeName, key);
    const db = await this.open();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, 'readwrite');
      const req = tx.objectStore(storeName).delete(key);
      req.onsuccess = () => resolve();
      req.onerror = () => reject(req.error);
    });
  }

  async getSetting(key, fallback = null) {
    const row = await this.get('settings', key);
    return row ? row.value : fallback;
  }

  async setSetting(key, value) {
    return this.put('settings', { key, value });
  }

  /**
   * Synchronizes authoritative Android campaigns into IndexedDB by campaign.id
   * and clientRequestId without creating duplicate entries.
   */
  async syncCampaignsFromAndroid(androidCampaigns) {
    const existing = await this.getAll('campaigns');
    const byClientReq = new Map(existing.map((c) => [c.clientRequestId, c]));

    for (const remote of androidCampaigns) {
      const prev = byClientReq.get(remote.clientRequestId);
      if (prev && prev.id !== remote.id) {
        await this.delete('campaigns', prev.id);
      }
      await this.put('campaigns', remote);
    }
    return this.getAll('campaigns');
  }
}

export const pawDb = new PawDatabase();
