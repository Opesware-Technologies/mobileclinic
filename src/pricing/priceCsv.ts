/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * CSV export / import of the clinic price list with a PREVIEW (D614). Header: category,code,name,priceXaf[,ledgerCode,ledgerName].
 * Every row is either accepted (create / update / unchanged) or rejected with a reason; nothing is guessed or defaulted.
 */
import { PRICE_CATEGORIES, isWholeXaf, type PriceBook, type PriceCategory } from './priceBook.ts';

export const MAX_PRICE_ROWS = 2000;

function splitCsvLine(line: string): string[] {
  const out: string[] = []; let cur = ''; let q = false;
  for (let i = 0; i < line.length; i++) {
    const c = line[i];
    if (q) { if (c === '"' && line[i + 1] === '"') { cur += '"'; i++; } else if (c === '"') q = false; else cur += c; }
    else if (c === '"') q = true; else if (c === ',') { out.push(cur); cur = ''; } else cur += c;
  }
  out.push(cur);
  return out.map((s) => s.trim());
}
const esc = (s: string | number) => { const v = String(s); return /[",\n\r]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v; };

export function exportPricesCsv(book: PriceBook): string {
  const lines = ['category,code,name,priceXaf'];
  for (const e of book.entries) lines.push([e.category, e.code, e.name, e.priceXaf].map(esc).join(','));
  return lines.join('\n') + '\n';
}

export interface PriceCsvRow { line: number; category: PriceCategory; code: string; name: string; priceXaf: number; ledgerCode?: string; ledgerName?: string }
export interface RejectedRow { line: number; reason: string; raw: string }
export type RowAction = 'create' | 'update' | 'unchanged';
export interface PricePreview {
  accepted: Array<PriceCsvRow & { action: RowAction; previousPriceXaf?: number }>;
  rejected: RejectedRow[];
  counts: { create: number; update: number; unchanged: number; rejected: number };
}

export interface PreviewOptions {
  /** Server tariffs need a ledger account when created; local ones do not. */
  requireLedgerForNew: boolean;
}

export function previewPricesCsv(text: string, book: PriceBook, opts: PreviewOptions = { requireLedgerForNew: false }): PricePreview {
  const accepted: PricePreview['accepted'] = []; const rejected: RejectedRow[] = [];
  const lines = text.split(/\r?\n/).filter((l) => l.trim());
  const fail = (line: number, reason: string, raw = ''): void => { rejected.push({ line, reason, raw }); };
  if (!lines.length) { fail(0, 'Nothing to import.'); return finish(); }
  const header = splitCsvLine(lines[0]).map((h) => h.toLowerCase());
  const col = (n: string) => header.indexOf(n.toLowerCase());
  const need = ['category', 'code', 'name', 'pricexaf'];
  if (need.some((n) => col(n) < 0)) { fail(1, 'Header must contain category, code, name, priceXaf.', lines[0]); return finish(); }
  if (lines.length - 1 > MAX_PRICE_ROWS) { fail(0, `At most ${MAX_PRICE_ROWS} rows per import.`); return finish(); }
  const byCode = new Map(book.entries.map((e) => [e.code.toLowerCase(), e]));
  const seen = new Set<string>();
  lines.slice(1).forEach((raw, i) => {
    const n = i + 2; const c = splitCsvLine(raw);
    const get = (name: string) => (col(name) >= 0 ? (c[col(name)] ?? '') : '');
    const category = get('category').toLowerCase() as PriceCategory;
    const code = get('code'); const name = get('name'); const priceText = get('priceXaf');
    if (!(PRICE_CATEGORIES as readonly string[]).includes(category)) return fail(n, `category must be one of ${PRICE_CATEGORIES.join(', ')}.`, raw);
    if (!code || !name) return fail(n, 'code and name are required.', raw);
    if (!/^\d+$/.test(priceText)) return fail(n, priceText === '' ? 'priceXaf is empty: a price is never guessed.' : 'priceXaf must be a whole number of XAF (no decimals, no negatives).', raw);
    const price = Number(priceText);
    if (!isWholeXaf(price) || !Number.isSafeInteger(price)) return fail(n, 'priceXaf is out of range.', raw);
    const key = code.toLowerCase();
    if (seen.has(key)) return fail(n, `duplicate code ${code} in this file.`, raw);
    seen.add(key);
    const ex = byCode.get(key);
    const row: PriceCsvRow = { line: n, category, code, name, priceXaf: price, ledgerCode: get('ledgerCode') || undefined, ledgerName: get('ledgerName') || undefined };
    if (!ex) {
      if (opts.requireLedgerForNew && (!row.ledgerCode || !row.ledgerName)) return fail(n, 'new tariff on the server needs ledgerCode and ledgerName columns.', raw);
      accepted.push({ ...row, action: 'create' });
    } else if (ex.priceXaf === price && ex.name === name && ex.category === category) accepted.push({ ...row, action: 'unchanged', previousPriceXaf: ex.priceXaf });
    else accepted.push({ ...row, action: 'update', previousPriceXaf: ex.priceXaf });
  });
  return finish();

  function finish(): PricePreview {
    const k = (a: RowAction) => accepted.filter((r) => r.action === a).length;
    return { accepted, rejected, counts: { create: k('create'), update: k('update'), unchanged: k('unchanged'), rejected: rejected.length } };
  }
}
