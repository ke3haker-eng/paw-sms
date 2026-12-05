import { t } from './i18n.js';
import { pawDb } from './storage/db.js';
import { normalizePhone, deduplicateRecipients, getRecipientGroups } from './utils/phone.js';
import { parseCsv, parseTxtOrBulk, toCsvExport } from './utils/csv.js';
import { analyzeSmsSegments, personalizeMessage } from './utils/sms.js';
import { bridgeClient, buildTransferBundle, isMixedContentBlocked } from './bridge/client.js';

const state = {
  lang: 'ar',
  theme: 'light',
  region: 'PS',
  view: 'overview',
  recipients: [],
  templates: [],
  campaigns: [],
  logs: [],
  selectedCampaignId: null,
  searchQuery: '',
  groupFilter: 'ALL',
  composer: {
    name: '',
    message: '',
    batchSize: 10,
    delayMs: 2000,
    simId: -1,
    group: 'ALL'
  }
};

function uuid() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID();
  return 'id-' + Math.random().toString(36).slice(2) + Date.now().toString(36);
}

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function showToast(message) {
  const container = document.getElementById('toast-container');
  const el = document.createElement('div');
  el.className = 'toast';
  el.textContent = message;
  container.appendChild(el);
  setTimeout(() => el.remove(), 3500);
}

function showConfirm(title, body) {
  return new Promise((resolve) => {
    const modal = document.getElementById('confirm-modal');
    document.getElementById('modal-title').textContent = title;
    document.getElementById('modal-body').textContent = body;
    modal.classList.remove('hidden');

    const cleanup = (result) => {
      modal.classList.add('hidden');
      document.getElementById('modal-confirm').onclick = null;
      document.getElementById('modal-cancel').onclick = null;
      resolve(result);
    };

    document.getElementById('modal-confirm').onclick = () => cleanup(true);
    document.getElementById('modal-cancel').onclick = () => cleanup(false);
  });
}

function applyLocaleAndTheme() {
  const html = document.documentElement;
  html.lang = state.lang;
  html.dir = state.lang === 'ar' ? 'rtl' : 'ltr';
  html.setAttribute('data-theme', state.theme);

  document.querySelectorAll('[data-i18n]').forEach((el) => {
    el.textContent = t(state.lang, el.dataset.i18n);
  });

  document.getElementById('btn-lang-top').textContent = state.lang === 'ar' ? 'EN' : 'AR';
  document.getElementById('btn-theme-top').textContent = state.theme === 'dark' ? '☀️' : '🌙';
}

function updateTopConnectionBar() {
  const dot = document.getElementById('top-conn-dot');
  const text = document.getElementById('top-conn-text');
  const devName = document.getElementById('top-device-name');
  const status = bridgeClient.deviceStatus;

  if (bridgeClient.connected && status) {
    dot.classList.add('online');
    text.textContent = t(state.lang, 'connected');
    devName.textContent = status.deviceName || 'Android';
  } else {
    dot.classList.remove('online');
    text.textContent = t(state.lang, 'disconnected');
    devName.textContent = '—';
  }
}

async function syncWithAndroid(silent = false) {
  if (!bridgeClient.baseUrl || !bridgeClient.token) {
    if (!silent) showToast(t(state.lang, 'unpaired'));
    return;
  }
  try {
    await bridgeClient.refreshStatus();
    const remoteCampaigns = await bridgeClient.listCampaigns();
    state.campaigns = await pawDb.syncCampaignsFromAndroid(remoteCampaigns);
    if (state.selectedCampaignId) {
      const logRes = await bridgeClient.getCampaignLogs(state.selectedCampaignId);
      state.logs = logRes.logs || [];
    }
    updateTopConnectionBar();
    render();
    if (!silent) showToast(t(state.lang, 'connected'));
  } catch (err) {
    updateTopConnectionBar();
    if (!silent) showToast(err.message);
  }
}

function downloadFile(filename, content, mime = 'text/plain;charset=utf-8') {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

function getFilteredRecipients() {
  const q = state.searchQuery.trim().toLowerCase();
  return state.recipients.filter((r) => {
    const groupOk = state.groupFilter === 'ALL' || getRecipientGroups(r).includes(state.groupFilter);
    const queryOk =
      !q ||
      (r.name || '').toLowerCase().includes(q) ||
      (r.normalizedPhone || '').toLowerCase().includes(q) ||
      (r.rawPhone || '').toLowerCase().includes(q);
    return groupOk && queryOk;
  });
}

function renderOverview() {
  const active = state.campaigns.filter((c) => ['QUEUED', 'RUNNING', 'PAUSED', 'CANCELLING'].includes(c.status));
  const sentTotal = state.campaigns.reduce((acc, c) => acc + (c.sentCount || 0), 0);
  const deliveredTotal = state.campaigns.reduce((acc, c) => acc + (c.deliveredCount || 0), 0);

  return `
    <div class="grid-4">
      <div class="card"><div class="stat-value">${state.recipients.length}</div><div class="stat-label">${t(state.lang, 'totalRecipients')}</div></div>
      <div class="card"><div class="stat-value">${active.length}</div><div class="stat-label">${t(state.lang, 'activeCampaigns')}</div></div>
      <div class="card"><div class="stat-value">${sentTotal}</div><div class="stat-label">${t(state.lang, 'sentMessages')}</div></div>
      <div class="card"><div class="stat-value">${deliveredTotal}</div><div class="stat-label">${t(state.lang, 'deliveredMessages')}</div></div>
    </div>
    <div class="card">
      <h3>${t(state.lang, 'carrierNotice')}</h3>
      <p class="alert">${t(state.lang, 'privacyNote')}</p>
    </div>
    <div class="card">
      <h3>${t(state.lang, 'navQueue')}</h3>
      ${renderCampaignListHtml(active.slice(0, 5))}
    </div>
  `;
}

function renderRecipients() {
  const groups = ['ALL', ...new Set(state.recipients.flatMap((r) => getRecipientGroups(r)))];
  const filtered = getFilteredRecipients();

  return `
    <div class="grid-2">
      <div class="card stack">
        <h3>${t(state.lang, 'addRecipient')}</h3>
        <div class="grid-2">
          <div>
            <label>${t(state.lang, 'name')}</label>
            <input id="rec-name" placeholder="أحمد" />
          </div>
          <div>
            <label>${t(state.lang, 'phone')}</label>
            <input id="rec-phone" placeholder="+970599123456" />
          </div>
        </div>
        <div>
          <label>${t(state.lang, 'group')}</label>
          <input id="rec-group" value="Default" />
        </div>
        <div class="row">
          <button class="btn" id="btn-add-rec">${t(state.lang, 'addRecipient')}</button>
          <label class="btn btn-outline" style="margin:0; cursor:pointer;">
            ${t(state.lang, 'importCsvTxt')}
            <input type="file" id="file-import-rec" accept=".csv,.txt" class="hidden" />
          </label>
        </div>
      </div>

      <div class="card stack">
        <h3>${t(state.lang, 'bulkPaste')}</h3>
        <textarea id="bulk-paste-text" rows="5" placeholder="+970599111222, أحمد&#10;0599333444, سارة"></textarea>
        <button class="btn btn-outline" id="btn-bulk-parse">${t(state.lang, 'parsePaste')}</button>
      </div>
    </div>

    <div class="card">
      <div class="row" style="margin-bottom: 12px;">
        <input id="rec-search" style="flex:1; min-width:200px;" value="${escapeHtml(state.searchQuery)}" placeholder="${t(state.lang, 'searchRecipients')}" />
        <select id="rec-group-filter" style="width:auto; min-width:160px;">
          ${groups.map((g) => `<option value="${escapeHtml(g)}" ${state.groupFilter === g ? 'selected' : ''}>${g === 'ALL' ? t(state.lang, 'allGroups') : escapeHtml(g)}</option>`).join('')}
        </select>
      </div>
      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>${t(state.lang, 'name')}</th>
              <th>${t(state.lang, 'phone')}</th>
              <th>${t(state.lang, 'group')}</th>
              <th>Status</th>
              <th>${t(state.lang, 'actions')}</th>
            </tr>
          </thead>
          <tbody>
            ${filtered
              .map(
                (r) => `
              <tr>
                <td>${escapeHtml(r.name || '—')}</td>
                <td dir="ltr">${escapeHtml(r.normalizedPhone || r.rawPhone)}</td>
                <td>${escapeHtml(getRecipientGroups(r).join(' • '))}</td>
                <td>${
                  r.isValid
                    ? `<span class="badge badge-ok">${t(state.lang, 'valid')}</span>`
                    : `<span class="badge badge-warn" title="${escapeHtml(r.validationWarning)}">${t(state.lang, 'invalid')}: ${escapeHtml(r.validationWarning || '')}</span>`
                }</td>
                <td><button class="btn btn-outline btn-sm" data-del-rec="${escapeHtml(r.id)}">${t(state.lang, 'delete')}</button></td>
              </tr>`
              )
              .join('')}
          </tbody>
        </table>
      </div>
    </div>
  `;
}

function renderComposer() {
  const groups = ['ALL', ...new Set(state.recipients.flatMap((r) => getRecipientGroups(r)))];
  const targetRecipients = state.recipients.filter(
    (r) => r.isValid && (state.composer.group === 'ALL' || getRecipientGroups(r).includes(state.composer.group))
  );
  const sample = targetRecipients[0] || {
    name: state.lang === 'ar' ? 'أحمد' : 'Ahmad',
    normalizedPhone: '+970599123456',
    customFields: { city: state.lang === 'ar' ? 'غزة' : 'Gaza' }
  };
  const previewText = personalizeMessage(state.composer.message, sample);
  const seg = analyzeSmsSegments(previewText);
  const sims = bridgeClient.deviceStatus?.sims || [];

  return `
    <div class="grid-2">
      <div class="card stack">
        <h3>${t(state.lang, 'navComposer')}</h3>
        <div>
          <label>${t(state.lang, 'campaignName')}</label>
          <input id="cmp-name" value="${escapeHtml(state.composer.name)}" placeholder="حملة ترحيب" />
        </div>
        <div class="grid-2">
          <div>
            <label>${t(state.lang, 'group')}</label>
            <select id="cmp-group">
              ${groups.map((g) => `<option value="${escapeHtml(g)}" ${state.composer.group === g ? 'selected' : ''}>${g === 'ALL' ? `${t(state.lang, 'allGroups')} (${state.recipients.filter((r) => r.isValid).length})` : escapeHtml(g)}</option>`).join('')}
            </select>
          </div>
          <div>
            <label>${t(state.lang, 'selectedSim')}</label>
            <select id="cmp-sim">
              <option value="-1">Default SIM</option>
              ${sims.map((s) => `<option value="${s.subscriptionId}" ${state.composer.simId === s.subscriptionId ? 'selected' : ''}>${escapeHtml(s.displayName)} (${escapeHtml(s.carrierName)})</option>`).join('')}
            </select>
          </div>
        </div>
        <div>
          <label>${t(state.lang, 'templates')}</label>
          <div class="row">
            <select id="cmp-template-select" style="flex:1;">
              <option value="">—</option>
              ${state.templates.map((tpl) => `<option value="${escapeHtml(tpl.id)}">${escapeHtml(tpl.name)}</option>`).join('')}
            </select>
            <button class="btn btn-outline btn-sm" id="btn-save-template">${t(state.lang, 'saveTemplate')}</button>
          </div>
        </div>
        <div>
          <label>${t(state.lang, 'messageText')} ({name}, {phone}, {custom})</label>
          <textarea id="cmp-message" rows="5" dir="auto">${escapeHtml(state.composer.message)}</textarea>
        </div>
        <div class="grid-2">
          <div>
            <label>${t(state.lang, 'batchSize')}</label>
            <input id="cmp-batch" type="number" min="1" max="50" value="${state.composer.batchSize}" />
          </div>
          <div>
            <label>${t(state.lang, 'delayMs')}</label>
            <input id="cmp-delay" type="number" min="500" max="60000" step="500" value="${state.composer.delayMs}" />
          </div>
        </div>
        <div class="row">
          <button class="btn" id="btn-submit-campaign" ${targetRecipients.length === 0 ? 'disabled' : ''}>${t(state.lang, 'submitToAndroid')} (${targetRecipients.length})</button>
          <button class="btn btn-outline" id="btn-export-bundle" ${targetRecipients.length === 0 ? 'disabled' : ''}>${t(state.lang, 'exportBundle')}</button>
        </div>
      </div>

      <div class="card stack">
        <h3>${t(state.lang, 'livePreview')}</h3>
        <div class="preview-bubble" id="cmp-preview" dir="auto">${escapeHtml(previewText || '...')}</div>
        <div class="grid-2">
          <div class="alert"><strong>${t(state.lang, 'encoding')}:</strong> <span id="seg-encoding">${seg.encoding}</span></div>
          <div class="alert"><strong>${t(state.lang, 'segments')}:</strong> <span id="seg-count">${seg.segmentCount}</span></div>
          <div class="alert"><strong>${t(state.lang, 'characters')}:</strong> <span id="seg-chars">${seg.characterCount} (${seg.unitCount})</span></div>
          <div class="alert"><strong>${t(state.lang, 'remaining')}:</strong> <span id="seg-rem">${seg.remaining}</span></div>
        </div>
        <p class="alert alert-warn">${t(state.lang, 'carrierNotice')}</p>
      </div>
    </div>
  `;
}

function renderCampaignListHtml(list) {
  if (!list.length) return '<p>—</p>';
  return list
    .map((c) => {
      const processed = Math.max(0, (c.totalRecipients || 0) - (c.pendingCount || 0));
      const pct = c.totalRecipients > 0 ? Math.round((processed / c.totalRecipients) * 100) : 0;
      return `
        <div class="card" style="margin-bottom:10px;">
          <div class="row" style="justify-content:space-between;">
            <strong>${escapeHtml(c.name)}</strong>
            <span class="badge">${escapeHtml(c.status)}</span>
          </div>
          <div class="progress-bar" style="margin:8px 0;"><div class="progress-fill" style="width:${pct}%"></div></div>
          <div class="row" style="font-size:0.85rem; color:var(--text-muted);">
            <span>Total: ${c.totalRecipients}</span>
            <span>Sent: ${c.sentCount}</span>
            <span>Delivered: ${c.deliveredCount}</span>
            <span>Failed: ${c.failedCount}</span>
            <span>Unknown: ${c.unknownCount}</span>
          </div>
          <div class="row" style="margin-top:10px;">
            ${['RUNNING', 'QUEUED'].includes(c.status) ? `<button class="btn btn-outline btn-sm" data-camp-action="pause" data-id="${escapeHtml(c.id)}">${t(state.lang, 'pause')}</button>` : ''}
            ${c.status === 'PAUSED' ? `<button class="btn btn-sm" data-camp-action="resume" data-id="${escapeHtml(c.id)}">${t(state.lang, 'resume')}</button>` : ''}
            ${['READY', 'QUEUED', 'RUNNING', 'PAUSED'].includes(c.status) ? `<button class="btn btn-danger btn-sm" data-camp-action="cancel" data-id="${escapeHtml(c.id)}">${t(state.lang, 'cancel')}</button>` : ''}
            ${c.failedCount > 0 ? `<button class="btn btn-outline btn-sm" data-camp-action="retry" data-id="${escapeHtml(c.id)}">${t(state.lang, 'retryFailed')}</button>` : ''}
            <button class="btn btn-outline btn-sm" data-camp-action="logs" data-id="${escapeHtml(c.id)}">${t(state.lang, 'navLogs')}</button>
          </div>
        </div>
      `;
    })
    .join('');
}

function renderQueue() {
  return `<div class="card"><h3>${t(state.lang, 'navQueue')}</h3>${renderCampaignListHtml(state.campaigns)}</div>`;
}

function renderLogs() {
  return `
    <div class="card stack">
      <div class="row" style="justify-content:space-between;">
        <h3>${t(state.lang, 'navLogs')}</h3>
        <select id="log-campaign-select" style="width:auto; min-width:220px;">
          <option value="">—</option>
          ${state.campaigns.map((c) => `<option value="${escapeHtml(c.id)}" ${state.selectedCampaignId === c.id ? 'selected' : ''}>${escapeHtml(c.name)} (${escapeHtml(c.status)})</option>`).join('')}
        </select>
      </div>
      <div class="table-wrap">
        <table>
          <thead><tr><th>${t(state.lang, 'name')}</th><th>${t(state.lang, 'phone')}</th><th>Status</th><th>Part</th><th>Message</th></tr></thead>
          <tbody>
            ${state.logs
              .map(
                (l) => `
              <tr>
                <td>${escapeHtml(l.recipientName || '—')}</td>
                <td dir="ltr">${escapeHtml(l.phone)}</td>
                <td><span class="badge">${escapeHtml(l.status)}</span></td>
                <td>${l.partIndex != null ? `${l.partIndex + 1}/${l.totalParts}` : '—'}</td>
                <td>${escapeHtml(l.message)}</td>
              </tr>`
              )
              .join('')}
          </tbody>
        </table>
      </div>
    </div>
  `;
}

function renderHistory() {
  return `
    <div class="card stack">
      <div class="row" style="justify-content:space-between;">
        <h3>${t(state.lang, 'navHistory')}</h3>
        <div class="row">
          <button class="btn btn-outline btn-sm" id="btn-export-csv">${t(state.lang, 'exportCsv')}</button>
          <button class="btn btn-outline btn-sm" id="btn-export-json">${t(state.lang, 'exportJson')}</button>
        </div>
      </div>
      ${renderCampaignListHtml(state.campaigns)}
    </div>
  `;
}

function renderConnection() {
  const st = bridgeClient.deviceStatus;
  const simName = st?.sims?.map((s) => s.displayName).join(', ') || '—';
  const pageProtocol = typeof window !== 'undefined' ? window.location.protocol : 'http:';

  return `
    <div class="card stack">
      <h3>${t(state.lang, 'navConnection')}</h3>
      ${pageProtocol === 'https:' ? `<div class="alert alert-warn">${t(state.lang, 'mixedContentWarn')}</div>` : ''}
      <div class="grid-2">
        <div class="alert"><strong>${t(state.lang, 'pairingStatus')}:</strong> ${st?.paired ? t(state.lang, 'paired') : t(state.lang, 'unpaired')}</div>
        <div class="alert"><strong>${t(state.lang, 'deviceName')}:</strong> ${escapeHtml(st?.deviceName || '—')}</div>
        <div class="alert"><strong>${t(state.lang, 'selectedSim')}:</strong> ${escapeHtml(simName)}</div>
        <div class="alert"><strong>${t(state.lang, 'currentCampaign')}:</strong> ${escapeHtml(st?.activeCampaign?.name || '—')}</div>
      </div>
      ${bridgeClient.lastError ? `<div class="alert alert-err"><strong>${t(state.lang, 'connectionErrors')}:</strong> ${escapeHtml(bridgeClient.lastError)}</div>` : ''}
      <div class="grid-2">
        <div>
          <label>${t(state.lang, 'bridgeUrl')}</label>
          <input id="conn-url" dir="ltr" value="${escapeHtml(bridgeClient.baseUrl || (pageProtocol === 'http:' && window.location.hostname ? window.location.origin : 'http://127.0.0.1:8765'))}" />
        </div>
        <div>
          <label>${t(state.lang, 'pairingPin')}</label>
          <input id="conn-pin" dir="ltr" placeholder="123456" />
        </div>
      </div>
      <div class="row">
        <button class="btn" id="btn-pair-connect">${t(state.lang, 'connectPair')}</button>
        <button class="btn btn-outline" id="btn-disconnect">${t(state.lang, 'disconnect')}</button>
      </div>
    </div>
  `;
}

function renderSettings() {
  return `
    <div class="card stack">
      <h3>${t(state.lang, 'navSettings')}</h3>
      <div class="grid-2">
        <div>
          <label>${t(state.lang, 'language')}</label>
          <select id="set-lang">
            <option value="ar" ${state.lang === 'ar' ? 'selected' : ''}>العربية (RTL)</option>
            <option value="en" ${state.lang === 'en' ? 'selected' : ''}>English (LTR)</option>
          </select>
        </div>
        <div>
          <label>${t(state.lang, 'theme')}</label>
          <select id="set-theme">
            <option value="light" ${state.theme === 'light' ? 'selected' : ''}>${t(state.lang, 'light')}</option>
            <option value="dark" ${state.theme === 'dark' ? 'selected' : ''}>${t(state.lang, 'dark')}</option>
          </select>
        </div>
      </div>
      <div>
        <label>${t(state.lang, 'defaultRegion')}</label>
        <input id="set-region" value="${escapeHtml(state.region)}" maxlength="2" />
      </div>
      <p class="alert">${t(state.lang, 'privacyNote')}</p>
    </div>
  `;
}

function render() {
  document.querySelectorAll('.nav-btn').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.view === state.view);
  });

  const main = document.getElementById('main-content');
  switch (state.view) {
    case 'overview': main.innerHTML = renderOverview(); break;
    case 'recipients': main.innerHTML = renderRecipients(); break;
    case 'composer': main.innerHTML = renderComposer(); break;
    case 'queue': main.innerHTML = renderQueue(); break;
    case 'logs': main.innerHTML = renderLogs(); break;
    case 'history': main.innerHTML = renderHistory(); break;
    case 'connection': main.innerHTML = renderConnection(); break;
    case 'settings': main.innerHTML = renderSettings(); break;
    default: main.innerHTML = renderOverview();
  }
  bindViewEvents();
}

function bindViewEvents() {
  // Recipients view
  document.getElementById('btn-add-rec')?.addEventListener('click', async () => {
    const name = document.getElementById('rec-name').value.trim();
    const rawPhone = document.getElementById('rec-phone').value.trim();
    const rawGroup = document.getElementById('rec-group').value.trim() || 'Default';
    const parsedGroups = rawGroup.split(/[,;|]/).map((g) => g.trim()).filter(Boolean);
    const groups = parsedGroups.length ? [...new Set(parsedGroups)] : ['Default'];
    if (!rawPhone) return;
    const norm = normalizePhone(rawPhone, state.region);
    const existing = state.recipients.find((x) => (x.normalizedPhone || x.rawPhone) === (norm.normalized || rawPhone));
    if (existing) {
      existing.groups = [...new Set([...getRecipientGroups(existing), ...groups])];
      existing.groupName = existing.groups[0];
      if (name) existing.name = name;
      await pawDb.put('recipients', existing);
      render();
      showToast('Merged groups into existing recipient');
      return;
    }
    const rec = {
      id: uuid(),
      name,
      rawPhone,
      normalizedPhone: norm.normalized,
      isValid: norm.isValid,
      validationWarning: norm.warning,
      groupName: groups[0],
      groups,
      customFields: {}
    };
    const { unique } = deduplicateRecipients([...state.recipients, rec]);
    await pawDb.put('recipients', rec);
    state.recipients = unique;
    render();
  });

  document.getElementById('file-import-rec')?.addEventListener('change', async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const text = await file.text();
    const rows = file.name.toLowerCase().endsWith('.csv') ? parseCsv(text) : parseTxtOrBulk(text);
    const mapped = rows.map((r) => {
      const norm = normalizePhone(r.phone, state.region);
      return {
        id: uuid(),
        name: r.name,
        rawPhone: r.phone,
        normalizedPhone: norm.normalized,
        isValid: norm.isValid,
        validationWarning: norm.warning,
        groupName: r.group || 'Default',
        customFields: r.customFields || {}
      };
    });
    const { unique, duplicates } = deduplicateRecipients([...state.recipients, ...mapped]);
    for (const r of unique) await pawDb.put('recipients', r);
    state.recipients = unique;
    render();
    showToast(`${mapped.length - duplicates} imported (${duplicates} ${t(state.lang, 'duplicateSkipped')})`);
  });

  document.getElementById('btn-bulk-parse')?.addEventListener('click', async () => {
    const text = document.getElementById('bulk-paste-text').value;
    const rows = parseTxtOrBulk(text);
    const mapped = rows.map((r) => {
      const norm = normalizePhone(r.phone, state.region);
      return {
        id: uuid(),
        name: r.name,
        rawPhone: r.phone,
        normalizedPhone: norm.normalized,
        isValid: norm.isValid,
        validationWarning: norm.warning,
        groupName: r.group || 'Imported',
        customFields: {}
      };
    });
    const { unique, duplicates } = deduplicateRecipients([...state.recipients, ...mapped]);
    for (const r of unique) await pawDb.put('recipients', r);
    state.recipients = unique;
    render();
    showToast(`${mapped.length - duplicates} added (${duplicates} ${t(state.lang, 'duplicateSkipped')})`);
  });

  document.getElementById('rec-search')?.addEventListener('input', (e) => {
    state.searchQuery = e.target.value;
    render();
  });
  document.getElementById('rec-group-filter')?.addEventListener('change', (e) => {
    state.groupFilter = e.target.value;
    render();
  });
  document.querySelectorAll('[data-del-rec]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const id = btn.dataset.delRec;
      await pawDb.delete('recipients', id);
      state.recipients = state.recipients.filter((r) => r.id !== id);
      render();
    });
  });

  // Composer view
  document.getElementById('cmp-name')?.addEventListener('input', (e) => { state.composer.name = e.target.value; });
  document.getElementById('cmp-group')?.addEventListener('change', (e) => { state.composer.group = e.target.value; render(); });
  document.getElementById('cmp-sim')?.addEventListener('change', (e) => { state.composer.simId = Number(e.target.value); });
  document.getElementById('cmp-batch')?.addEventListener('input', (e) => { state.composer.batchSize = Number(e.target.value) || 10; });
  document.getElementById('cmp-delay')?.addEventListener('input', (e) => { state.composer.delayMs = Number(e.target.value) || 2000; });

  document.getElementById('cmp-message')?.addEventListener('input', (e) => {
    state.composer.message = e.target.value;
    const sample = state.recipients.find((r) => r.isValid) || { name: 'أحمد', normalizedPhone: '+970599123456' };
    const prev = personalizeMessage(state.composer.message, sample);
    const seg = analyzeSmsSegments(prev);
    document.getElementById('cmp-preview').textContent = prev || '...';
    document.getElementById('seg-encoding').textContent = seg.encoding;
    document.getElementById('seg-count').textContent = String(seg.segmentCount);
    document.getElementById('seg-chars').textContent = `${seg.characterCount} (${seg.unitCount})`;
    document.getElementById('seg-rem').textContent = String(seg.remaining);
  });

  document.getElementById('btn-save-template')?.addEventListener('click', async () => {
    if (!state.composer.message.trim()) return;
    const tpl = {
      id: uuid(),
      name: state.composer.name.trim() || `Template ${state.templates.length + 1}`,
      body: state.composer.message
    };
    await pawDb.put('templates', tpl);
    state.templates.push(tpl);
    render();
    showToast('Template saved');
  });

  document.getElementById('cmp-template-select')?.addEventListener('change', (e) => {
    const tpl = state.templates.find((x) => x.id === e.target.value);
    if (tpl) {
      state.composer.message = tpl.body;
      render();
    }
  });

  document.getElementById('btn-submit-campaign')?.addEventListener('click', async () => {
    if (!state.composer.message.trim()) {
      showToast('Message is empty');
      return;
    }
    const ok = await showConfirm(t(state.lang, 'confirmSendTitle'), t(state.lang, 'confirmSendBody'));
    if (!ok) return;

    const target = state.recipients.filter(
      (r) => r.isValid && (state.composer.group === 'ALL' || getRecipientGroups(r).includes(state.composer.group))
    );
    const payload = {
      clientRequestId: uuid(),
      name: state.composer.name.trim() || `Campaign ${new Date().toLocaleTimeString()}`,
      messageTemplate: state.composer.message,
      simSubscriptionId: state.composer.simId,
      batchSize: state.composer.batchSize,
      delayMs: state.composer.delayMs,
      recipients: target.map((r) => ({
        name: r.name,
        phone: r.normalizedPhone || r.rawPhone,
        group: getRecipientGroups(r)[0] || 'Default',
        groups: getRecipientGroups(r),
        customFields: r.customFields || {}
      }))
    };

    try {
      const res = await bridgeClient.submitCampaign(payload);
      state.campaigns = await pawDb.syncCampaignsFromAndroid([res.campaign]);
      state.view = 'queue';
      render();
      showToast(res.awaitingDeviceConfirmation ? 'Sent to Android — confirm on phone!' : 'Campaign queued on Android');
    } catch (err) {
      showToast(err.message);
    }
  });

  document.getElementById('btn-export-bundle')?.addEventListener('click', () => {
    const target = state.recipients.filter(
      (r) => r.isValid && (state.composer.group === 'ALL' || getRecipientGroups(r).includes(state.composer.group))
    );
    const bundle = buildTransferBundle({
      clientRequestId: uuid(),
      name: state.composer.name.trim() || 'PAW Campaign',
      messageTemplate: state.composer.message,
      batchSize: state.composer.batchSize,
      delayMs: state.composer.delayMs,
      simSubscriptionId: state.composer.simId,
      recipients: target
    });
    downloadFile(`${bundle.campaignName.replace(/\s+/g, '_')}.paw.json`, JSON.stringify(bundle, null, 2), 'application/json');
  });

  // Campaign actions
  document.querySelectorAll('[data-camp-action]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const action = btn.dataset.campAction;
      const id = btn.dataset.id;
      try {
        if (action === 'pause') await bridgeClient.pauseCampaign(id);
        if (action === 'resume') await bridgeClient.resumeCampaign(id);
        if (action === 'cancel') await bridgeClient.cancelCampaign(id);
        if (action === 'retry') await bridgeClient.retryFailed(id);
        if (action === 'logs') {
          state.selectedCampaignId = id;
          state.view = 'logs';
        }
        await syncWithAndroid(true);
        render();
      } catch (err) {
        showToast(err.message);
      }
    });
  });

  document.getElementById('log-campaign-select')?.addEventListener('change', async (e) => {
    state.selectedCampaignId = e.target.value || null;
    if (state.selectedCampaignId) {
      try {
        const res = await bridgeClient.getCampaignLogs(state.selectedCampaignId);
        state.logs = res.logs || [];
      } catch (err) {
        showToast(err.message);
      }
    } else {
      state.logs = [];
    }
    render();
  });

  // Exports
  document.getElementById('btn-export-csv')?.addEventListener('click', () => {
    const csv = toCsvExport(
      ['ID', 'Name', 'Status', 'Total', 'Sent', 'Delivered', 'Failed', 'Unknown'],
      state.campaigns.map((c) => [c.id, c.name, c.status, c.totalRecipients, c.sentCount, c.deliveredCount, c.failedCount, c.unknownCount])
    );
    downloadFile('paw-campaigns-report.csv', csv, 'text/csv;charset=utf-8');
  });
  document.getElementById('btn-export-json')?.addEventListener('click', () => {
    downloadFile('paw-campaigns-report.json', JSON.stringify(state.campaigns, null, 2), 'application/json');
  });

  // Connection
  document.getElementById('btn-pair-connect')?.addEventListener('click', async () => {
    const url = document.getElementById('conn-url').value.trim();
    const pin = document.getElementById('conn-pin').value.trim();
    bridgeClient.configure(url, bridgeClient.token);
    await pawDb.setSetting('bridgeUrl', url);
    try {
      if (pin) {
        const res = await bridgeClient.pair(pin);
        await pawDb.setSetting('bridgeToken', res.token);
        showToast(t(state.lang, 'paired'));
      } else {
        await syncWithAndroid(false);
      }
      updateTopConnectionBar();
      render();
    } catch (err) {
      showToast(err.message);
      render();
    }
  });

  document.getElementById('btn-disconnect')?.addEventListener('click', async () => {
    bridgeClient.disconnectWebSocket();
    bridgeClient.configure(bridgeClient.baseUrl, '');
    bridgeClient.deviceStatus = null;
    await pawDb.setSetting('bridgeToken', '');
    updateTopConnectionBar();
    render();
  });

  // Settings
  document.getElementById('set-lang')?.addEventListener('change', async (e) => {
    state.lang = e.target.value;
    await pawDb.setSetting('lang', state.lang);
    applyLocaleAndTheme();
    render();
  });
  document.getElementById('set-theme')?.addEventListener('change', async (e) => {
    state.theme = e.target.value;
    await pawDb.setSetting('theme', state.theme);
    applyLocaleAndTheme();
  });
  document.getElementById('set-region')?.addEventListener('change', async (e) => {
    state.region = e.target.value.toUpperCase().slice(0, 2) || 'PS';
    await pawDb.setSetting('region', state.region);
  });
}

async function init() {
  state.lang = await pawDb.getSetting('lang', 'ar');
  state.theme = await pawDb.getSetting('theme', 'light');
  state.region = await pawDb.getSetting('region', 'PS');
  state.recipients = await pawDb.getAll('recipients');
  state.templates = await pawDb.getAll('templates');
  state.campaigns = await pawDb.getAll('campaigns');

  const savedUrl = await pawDb.getSetting('bridgeUrl', '');
  const savedToken = await pawDb.getSetting('bridgeToken', '');
  if (savedUrl) {
    bridgeClient.configure(savedUrl, savedToken || '');
    if (savedToken) {
      syncWithAndroid(true);
      bridgeClient.connectWebSocket();
    }
  }

  bridgeClient.onUpdate((evt) => {
    if (evt.type === 'ws_event' && evt.event?.campaign) {
      pawDb.syncCampaignsFromAndroid([evt.event.campaign]).then((list) => {
        state.campaigns = list;
        if (['overview', 'queue', 'history'].includes(state.view)) render();
      });
    }
    updateTopConnectionBar();
  });

  document.querySelectorAll('.nav-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.view = btn.dataset.view;
      render();
    });
  });

  document.getElementById('btn-lang-top').addEventListener('click', async () => {
    state.lang = state.lang === 'ar' ? 'en' : 'ar';
    await pawDb.setSetting('lang', state.lang);
    applyLocaleAndTheme();
    render();
  });

  document.getElementById('btn-theme-top').addEventListener('click', async () => {
    state.theme = state.theme === 'dark' ? 'light' : 'dark';
    await pawDb.setSetting('theme', state.theme);
    applyLocaleAndTheme();
  });

  document.getElementById('btn-sync-top').addEventListener('click', () => syncWithAndroid(false));

  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('./service-worker.js').catch(() => {});
  }

  applyLocaleAndTheme();
  updateTopConnectionBar();
  render();
}

init();
