const GSM7_BASIC =
  "@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ\u001BÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡" +
  "ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà";
const GSM7_EXTENDED = "^{}\\[~]|€";

const BASIC_SET = new Set([...GSM7_BASIC]);
const EXTENDED_SET = new Set([...GSM7_EXTENDED]);

export function analyzeSmsSegments(text) {
  const str = String(text || '');
  if (str.length === 0) {
    return {
      encoding: 'GSM-7',
      characterCount: 0,
      unitCount: 0,
      segmentCount: 0,
      maxPerSingle: 160,
      maxPerMulti: 153,
      remaining: 160
    };
  }

  let isGsm7 = true;
  let septets = 0;
  for (const ch of str) {
    if (BASIC_SET.has(ch)) {
      septets += 1;
    } else if (EXTENDED_SET.has(ch)) {
      septets += 2;
    } else {
      isGsm7 = false;
      break;
    }
  }

  if (isGsm7) {
    const single = 160;
    const multi = 153;
    const segments = septets <= single ? 1 : Math.ceil(septets / multi);
    const limit = segments <= 1 ? single : segments * multi;
    return {
      encoding: 'GSM-7',
      characterCount: str.length,
      unitCount: septets,
      segmentCount: segments,
      maxPerSingle: single,
      maxPerMulti: multi,
      remaining: Math.max(0, limit - septets)
    };
  }

  const single = 70;
  const multi = 67;
  const units = str.length; // UTF-16 code units
  const segments = units <= single ? 1 : Math.ceil(units / multi);
  const limit = segments <= 1 ? single : segments * multi;
  return {
    encoding: 'UCS-2',
    characterCount: str.length,
    unitCount: units,
    segmentCount: segments,
    maxPerSingle: single,
    maxPerMulti: multi,
    remaining: Math.max(0, limit - units)
  };
}

export function personalizeMessage(template, recipient = {}) {
  const tpl = String(template || '');
  if (!tpl) return '';
  const lookup = {};
  if (recipient.customFields) {
    for (const [k, v] of Object.entries(recipient.customFields)) {
      lookup[k.toLowerCase().trim()] = String(v ?? '');
    }
  }
  lookup.name = String(recipient.name ?? '');
  lookup.phone = String(recipient.normalizedPhone || recipient.rawPhone || recipient.phone || '');

  return tpl.replace(/\{([a-zA-Z0-9_\-\u0600-\u06FF]+)\}/g, (match, key) => {
    const k = key.toLowerCase().trim();
    return Object.prototype.hasOwnProperty.call(lookup, k) ? lookup[k] : match;
  });
}
