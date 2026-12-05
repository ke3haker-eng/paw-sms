export function detectDelimiter(headerLine) {
  const candidates = [',', ';', '\t', '|'];
  let best = ',';
  let bestCount = -1;
  for (const d of candidates) {
    const count = headerLine.split(d).length - 1;
    if (count > bestCount) {
      bestCount = count;
      best = d;
    }
  }
  return best;
}

function splitCsvRecords(content) {
  const records = [];
  let current = '';
  let inQuotes = false;
  for (let i = 0; i < content.length; i++) {
    const ch = content[i];
    if (ch === '"') {
      inQuotes = !inQuotes;
      current += ch;
    } else if ((ch === '\n' || ch === '\r') && !inQuotes) {
      if (ch === '\r' && content[i + 1] === '\n') i++;
      if (current.length > 0) {
        records.push(current);
        current = '';
      }
    } else {
      current += ch;
    }
  }
  if (current.length > 0) records.push(current);
  return records;
}

function parseCsvLine(line, delimiter) {
  const result = [];
  let current = '';
  let inQuotes = false;
  for (let i = 0; i < line.length; i++) {
    const ch = line[i];
    if (ch === '"') {
      if (inQuotes && line[i + 1] === '"') {
        current += '"';
        i++;
      } else {
        inQuotes = !inQuotes;
      }
    } else if (ch === delimiter && !inQuotes) {
      result.push(current);
      current = '';
    } else {
      current += ch;
    }
  }
  result.push(current);
  return result;
}

export function parseCsv(content) {
  const cleaned = String(content || '').replace(/^\uFEFF/, '').trim();
  if (!cleaned) return [];

  const records = splitCsvRecords(cleaned);
  if (records.length === 0) return [];

  const delimiter = detectDelimiter(records[0]);
  const firstRow = parseCsvLine(records[0], delimiter).map((c) => c.trim());
  const hasHeader = firstRow.some((h) => {
    const l = h.toLowerCase();
    return ['phone', 'mobile', 'number', 'tel', 'name', 'هاتف', 'رقم', 'اسم'].some((k) => l.includes(k));
  });

  const headers = hasHeader ? firstRow : ['phone', 'name', 'group'];
  const startIdx = hasHeader ? 1 : 0;

  let phoneIdx = headers.findIndex((h) => {
    const l = h.toLowerCase();
    return ['phone', 'mobile', 'number', 'tel', 'msisdn', 'هاتف', 'رقم', 'جوال'].some((k) => l.includes(k));
  });
  if (phoneIdx < 0) phoneIdx = 0;

  const nameIdx = headers.findIndex((h) => {
    const l = h.toLowerCase();
    return ['name', 'fullname', 'full_name', 'contact', 'اسم'].some((k) => l.includes(k));
  });

  const groupIdx = headers.findIndex((h) => {
    const l = h.toLowerCase();
    return ['group', 'category', 'tag', 'list', 'مجموعة'].some((k) => l.includes(k));
  });

  const rows = [];
  for (let i = startIdx; i < records.length; i++) {
    const cols = parseCsvLine(records[i], delimiter);
    if (cols.every((c) => !c.trim())) continue;
    const phone = (cols[phoneIdx] || '').trim();
    if (!phone) continue;

    const name = nameIdx >= 0 ? (cols[nameIdx] || '').trim() : '';
    const group = (groupIdx >= 0 ? (cols[groupIdx] || '').trim() : '') || 'Default';
    const customFields = {};
    headers.forEach((header, idx) => {
      if (idx !== phoneIdx && idx !== nameIdx && idx !== groupIdx && header.trim()) {
        customFields[header.trim()] = (cols[idx] || '').trim();
      }
    });

    rows.push({ name, phone, group, customFields });
  }
  return rows;
}

export function parseTxtOrBulk(content, defaultGroup = 'Imported') {
  const cleaned = String(content || '').replace(/^\uFEFF/, '').trim();
  if (!cleaned) return [];

  const rows = [];
  for (const rawLine of cleaned.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#')) continue;
    const parts = line.split(/[,;\t|]/).map((p) => p.trim());
    if (parts.length >= 2 && /\d/.test(parts[0]) && !/\d/.test(parts[1])) {
      rows.push({ name: parts[1], phone: parts[0], group: parts[2] || defaultGroup, customFields: {} });
    } else if (parts.length >= 2 && /\d/.test(parts[1])) {
      rows.push({ name: parts[0], phone: parts[1], group: parts[2] || defaultGroup, customFields: {} });
    } else if (/\d/.test(parts[0])) {
      rows.push({ name: '', phone: parts[0], group: defaultGroup, customFields: {} });
    }
  }
  return rows;
}

export function toCsvExport(headers, rows) {
  const escape = (val) => {
    const s = String(val ?? '');
    if (/[",\n\r]/.test(s)) return `"${s.replace(/"/g, '""')}"`;
    return s;
  };
  const lines = [headers.map(escape).join(',')];
  for (const row of rows) {
    lines.push(row.map(escape).join(','));
  }
  return '\uFEFF' + lines.join('\r\n');
}
