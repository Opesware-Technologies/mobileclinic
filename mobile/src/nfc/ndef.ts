/**
 * Pure NDEF helpers for OPES health ID cards (no native code, unit-tested). A card carries ONE NDEF record:
 *  - a well-known URI record (TNF 1, type "U") `https://<domain>/h/<token>`, or
 *  - an external-type record (TNF 4) `opeshealth.net:hid` whose payload is the token.
 * The token `v1.<healthIdRef>.<keyId>.<sig>` is opaque and signed by the server; it is never PHI and must never be logged.
 */
export const EXTERNAL_TYPE = 'opeshealth.net:hid';
export const TNF_WELL_KNOWN = 0x01;
export const TNF_EXTERNAL = 0x04;
const TOKEN = /^v1\.[A-Za-z0-9_-]{22}\.[a-z0-9]{1,16}\.[A-Za-z0-9_-]{22}$/;
/** NFC Forum URI identifier codes (the subset a health card can use). */
const URI_PREFIX: Record<number, string> = { 0x00: '', 0x01: 'http://www.', 0x02: 'https://www.', 0x03: 'http://', 0x04: 'https://' };

export interface NdefRecordLike { tnf: number; type: number[] | Uint8Array | string; payload: number[] | Uint8Array }

const bytes = (b: number[] | Uint8Array | string): number[] => (typeof b === 'string' ? Array.from(b, (c) => c.charCodeAt(0)) : Array.from(b));
const ascii = (b: number[]) => String.fromCharCode(...b);
function utf8(b: number[]): string {
  try { return decodeURIComponent(b.map((x) => `%${x.toString(16).padStart(2, '0')}`).join('')); } catch { return ''; }
}

export const isHealthIdToken = (s: string): boolean => TOKEN.test(s);

/** The token inside a URI (https only, path /h/<token>) or a bare token; null otherwise. */
export function tokenFromText(text: string): string | null {
  const s = text.trim();
  if (isHealthIdToken(s)) return s;
  const m = /^https:\/\/[^/\s?#]+(?:\/[^\s?#]*)?\/h\/([^/?#\s]+)\/?(?:[?#].*)?$/.exec(s);
  return m && isHealthIdToken(m[1]!) ? m[1]! : null;
}

/**
 * The scanned payload to send to POST /health-id-tags/resolve: the first record that is an OPES health ID (URI or external type).
 * Returns the full URI for a URI record (the server re-extracts the token) and the bare token for an external record. null = not a health card.
 */
export function payloadFromRecords(records: readonly NdefRecordLike[] | null | undefined): string | null {
  for (const r of records ?? []) {
    const type = ascii(bytes(r.type));
    const p = bytes(r.payload);
    if (r.tnf === TNF_WELL_KNOWN && type === 'U' && p.length > 1) {
      const prefix = URI_PREFIX[p[0]!];
      if (prefix === undefined) continue;
      const uri = prefix + utf8(p.slice(1));
      if (tokenFromText(uri)) return uri;
    } else if (r.tnf === TNF_EXTERNAL && type === EXTERNAL_TYPE) {
      const tok = utf8(p).trim();
      if (isHealthIdToken(tok)) return tok;
    }
  }
  return null;
}

/** The single record to write: the URI when the server sent one, else the external type (payload = token). */
export function recordToWrite(ndef: { uri: string | null; token: string }): NdefRecordLike {
  if (!isHealthIdToken(ndef.token)) throw new Error('not a health ID token');
  if (ndef.uri && tokenFromText(ndef.uri) === ndef.token) {
    const rest = ndef.uri.slice('https://'.length);
    return { tnf: TNF_WELL_KNOWN, type: bytes('U'), payload: [0x04, ...bytes(rest)] };
  }
  return { tnf: TNF_EXTERNAL, type: bytes(EXTERNAL_TYPE), payload: bytes(ndef.token) };
}
