import test from 'node:test';
import assert from 'node:assert/strict';

import { normalizePhone, deduplicateRecipients } from '../js/utils/phone.js';
import { parseCsv, parseTxtOrBulk, toCsvExport } from '../js/utils/csv.js';
import { analyzeSmsSegments, personalizeMessage } from '../js/utils/sms.js';
import { PawDatabase } from '../js/storage/db.js';
import { LocalBridgeClient, buildTransferBundle, isMixedContentBlocked } from '../js/bridge/client.js';

test('Phone normalization: converts Arabic-Indic digits and formats E.164', () => {
  const res = normalizePhone('٠٥٩٩١٢٣٤٥٦', 'PS');
  assert.equal(res.isValid, true);
  assert.equal(res.normalized, '+970599123456');
});

test('Phone normalization: flags invalid short numbers and detects duplicates', () => {
  const bad = normalizePhone('1234', 'PS');
  assert.equal(bad.isValid, false);
  assert.ok(bad.warning);

  const r1 = { id: '1', normalizedPhone: '+970599111222' };
  const r2 = { id: '2', normalizedPhone: '+970599111222' };
  const r3 = { id: '3', normalizedPhone: '+970599333444' };
  const dedup = deduplicateRecipients([r1, r2, r3]);
  assert.equal(dedup.unique.length, 2);
  assert.equal(dedup.duplicates, 1);
});

test('CSV parsing: handles UTF-8 BOM, quoted fields, Arabic headers, and custom columns', () => {
  const csv = '\uFEFFالاسم,الهاتف,المجموعة,المدينة\n"علي, حسن",+970599111222,VIP,غزة\nسارة,0599333444,,نابلس';
  const rows = parseCsv(csv);
  assert.equal(rows.length, 2);
  assert.equal(rows[0].name, 'علي, حسن');
  assert.equal(rows[0].group, 'VIP');
  assert.equal(rows[0].customFields['المدينة'], 'غزة');
  assert.equal(rows[1].group, 'Default');
});

test('TXT bulk paste parsing and CSV export', () => {
  const txt = '# comment\n+970599111222, Ahmad\nSara;0599333444;Team';
  const rows = parseTxtOrBulk(txt);
  assert.equal(rows.length, 2);
  assert.equal(rows[0].name, 'Ahmad');
  assert.equal(rows[1].group, 'Team');

  const exported = toCsvExport(['Name', 'Phone'], [['Ali, Jr', '+970599111222']]);
  assert.ok(exported.startsWith('\uFEFFName,Phone\r\n"Ali, Jr",+970599111222'));
});

test('SMS segmentation: GSM-7 basic, extended chars, and UCS-2 Arabic boundaries', () => {
  assert.equal(analyzeSmsSegments('').segmentCount, 0);
  assert.equal(analyzeSmsSegments('a'.repeat(160)).segmentCount, 1);
  assert.equal(analyzeSmsSegments('a'.repeat(161)).segmentCount, 2);
  assert.equal(analyzeSmsSegments('€'.repeat(80)).segmentCount, 1);
  assert.equal(analyzeSmsSegments('€'.repeat(81)).segmentCount, 2);

  const ar1 = analyzeSmsSegments('م'.repeat(70));
  assert.equal(ar1.encoding, 'UCS-2');
  assert.equal(ar1.segmentCount, 1);
  assert.equal(analyzeSmsSegments('م'.repeat(71)).segmentCount, 2);
});

test('Personalization: substitutes {name}, {phone}, and custom columns', () => {
  const out = personalizeMessage('مرحبا {name}، رقمك {phone} وطلبك {order_id}', {
    name: 'أحمد',
    normalizedPhone: '+970599123456',
    customFields: { order_id: 'ORD-99' }
  });
  assert.equal(out, 'مرحبا أحمد، رقمك +970599123456 وطلبك ORD-99');
});

test('Mixed content policy: blocks HTTPS -> LAN HTTP but allows 127.0.0.1', () => {
  assert.equal(isMixedContentBlocked('https:', 'http://192.168.1.25:8765'), true);
  assert.equal(isMixedContentBlocked('https:', 'http://127.0.0.1:8765'), false);
  assert.equal(isMixedContentBlocked('https:', 'http://localhost:8765'), false);
  assert.equal(isMixedContentBlocked('http:', 'http://192.168.1.25:8765'), false);
});

test('Bridge authentication & campaign synchronization without duplicates', async () => {
  const db = new PawDatabase();
  await db.put('campaigns', { id: 'local-temp', clientRequestId: 'req-1', name: 'Draft', status: 'READY' });
  const synced = await db.syncCampaignsFromAndroid([
    { id: 'android-uuid-1', clientRequestId: 'req-1', name: 'Draft', status: 'RUNNING', sentCount: 3 }
  ]);
  assert.equal(synced.length, 1);
  assert.equal(synced[0].id, 'android-uuid-1');
  assert.equal(synced[0].status, 'RUNNING');

  const bundle = buildTransferBundle({
    clientRequestId: 'req-2',
    name: 'Test Bundle',
    messageTemplate: 'Hi {name}',
    recipients: [{ name: 'Ali', normalizedPhone: '+970599111222' }]
  });
  assert.equal(bundle.format, 'paw-campaign-v1');
  assert.equal(bundle.recipients.length, 1);

  const client = new LocalBridgeClient();
  client.configure('http://127.0.0.1:8765', 'secret-token');
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (_url, opts) => {
    assert.equal(opts.headers.Authorization, 'Bearer secret-token');
    return new Response(JSON.stringify({ ok: true, deviceName: 'Pixel' }), { status: 200 });
  };
  try {
    const health = await client.checkHealth();
    assert.equal(health.deviceName, 'Pixel');
  } finally {
    globalThis.fetch = originalFetch;
  }
});
