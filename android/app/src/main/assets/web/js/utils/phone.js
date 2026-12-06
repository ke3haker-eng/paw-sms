const COUNTRY_CALLING_CODES = {
  PS: '970',
  IL: '972',
  JO: '962',
  EG: '20',
  SA: '966',
  AE: '971',
  KW: '965',
  QA: '974',
  BH: '973',
  OM: '968',
  LB: '961',
  SY: '963',
  IQ: '964',
  MA: '212',
  TN: '216',
  DZ: '213',
  US: '1',
  CA: '1',
  GB: '44',
  DE: '49',
  FR: '33',
  TR: '90'
};

export function convertArabicDigits(input) {
  return String(input || '').replace(/[\u0660-\u0669\u06F0-\u06F9]/g, (ch) => {
    const code = ch.charCodeAt(0);
    if (code >= 0x0660 && code <= 0x0669) return String(code - 0x0660);
    return String(code - 0x06F0);
  });
}

/**
 * Normalizes phone numbers to E.164 format and flags invalid numbers.
 * Mirrors the Android libphonenumber normalization rules for web preview/validation.
 */
export function normalizePhone(rawInput, defaultRegion = 'PS') {
  const raw = String(rawInput || '').trim();
  if (!raw) {
    return { raw, normalized: '', isValid: false, warning: 'Empty phone number' };
  }

  let cleaned = convertArabicDigits(raw).replace(/[\s\-().]/g, '');
  if (cleaned.startsWith('00')) {
    cleaned = '+' + cleaned.slice(2);
  }

  if (cleaned.startsWith('+')) {
    const digits = cleaned.slice(1);
    if (!/^\d+$/.test(digits)) {
      return { raw, normalized: cleaned, isValid: false, warning: 'Contains non-digit characters' };
    }
    if (digits.length < 8 || digits.length > 15) {
      return { raw, normalized: cleaned, isValid: false, warning: 'E.164 length must be 8–15 digits' };
    }
    return { raw, normalized: '+' + digits, isValid: true, warning: null };
  }

  if (!/^\d+$/.test(cleaned)) {
    return { raw, normalized: cleaned, isValid: false, warning: 'Contains non-digit characters' };
  }

  const dialCode = COUNTRY_CALLING_CODES[String(defaultRegion || 'PS').toUpperCase()] || '970';
  let national = cleaned;
  if (national.startsWith('0')) {
    national = national.slice(1);
  }
  const e164 = `+${dialCode}${national}`;
  const totalDigits = e164.length - 1;
  if (totalDigits < 8 || totalDigits > 15) {
    return { raw, normalized: e164, isValid: false, warning: 'Invalid national number length' };
  }
  return { raw, normalized: e164, isValid: true, warning: null };
}

export function deduplicateRecipients(list) {
  const seen = new Set();
  const unique = [];
  let duplicates = 0;
  for (const item of list) {
    const key = item.normalizedPhone || item.rawPhone;
    if (!key || seen.has(key)) {
      duplicates++;
      continue;
    }
    seen.add(key);
    unique.push(item);
  }
  return { unique, duplicates };
}

export function getRecipientGroups(r) {
  if (Array.isArray(r?.groups) && r.groups.length > 0) return r.groups;
  return [r?.groupName || 'Default'];
}
