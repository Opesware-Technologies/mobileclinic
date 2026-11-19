import type { ConfirmedLine, RxAlert, RxDispensing, RxOrder, RxReview, RxReviewLine } from './types';

/** Pure pharmacy rules mirrored from the server (the server is authoritative and re-checks every one). */

export const MIN_REASON = 5;

/** The order that covers the worklist item: same consultation, contains the medication, newest actionable first. */
export function orderForItem(orders: RxOrder[], medicationId: string | undefined): RxOrder | null {
  const rank = (s: string) => (s === 'ordered' ? 0 : s === 'pharmacist_verified' || s === 'partially_dispensed' ? 1 : s === 'dispensed' ? 2 : 3);
  const hits = orders.filter((o) => !medicationId || o.lines.some((l) => l.medicationId === medicationId)).filter((o) => o.state !== 'cancelled');
  hits.sort((a, b) => rank(a.state) - rank(b.state));
  return hits[0] ?? null;
}

export const canVerify = (o: RxOrder) => o.state === 'ordered';
export const canDispense = (o: RxOrder) => o.state === 'pharmacist_verified' || o.state === 'partially_dispensed';

/** Alerts that still need a reason (at least MIN_REASON characters). */
export function missingOverrides(alerts: RxAlert[], reasons: Record<string, string>): string[] {
  return alerts.filter((a) => a.overrideRequired && (reasons[a.key] ?? '').trim().length < MIN_REASON).map((a) => a.key);
}

export type SeverityTone = 'critical' | 'warning' | 'neutral';
export function severityTone(sev: string): SeverityTone {
  const s = sev.toLowerCase();
  if (s === 'contraindicated' || s === 'major' || s === 'severe' || s === 'high') return 'critical';
  if (s === 'moderate' || s === 'medium') return 'warning';
  return 'neutral';
}

/** Barcode as the server compares it: trimmed, GS1 symbology prefix ("]C1", "]E0"...) dropped. */
export function normaliseBarcode(raw: string | null | undefined): string | null {
  if (!raw) return null;
  let s = raw.trim();
  if (s.length > 3 && s.startsWith(']')) s = s.slice(3);
  return s || null;
}

/** Local pre-check of a scan against the barcodes registered for the line (the server decides; this only gives instant feedback). */
export function scanMatches(line: RxReviewLine, raw: string): boolean | null {
  const code = normaliseBarcode(raw);
  if (!code) return null;
  if (line.barcodes.length === 0) return null;
  return line.barcodes.includes(code);
}

export interface LineDraft { quantity: string; barcode: string | null; skipReason: string; lotOverride: string | null; lotReason: string }
export const emptyDraft = (remaining: number): LineDraft => ({ quantity: String(remaining), barcode: null, skipReason: '', lotOverride: null, lotReason: '' });

export type DraftProblem = { lineNo: number; problem: 'quantity' | 'scan' | 'lotReason' };

/** Validates the confirm-sheet drafts: a positive whole quantity no larger than what remains (partial allowed), a scan or a skip reason, a reason for a non-FEFO lot. */
export function validateDrafts(lines: RxReviewLine[], drafts: Record<number, LineDraft>, selected: Record<number, boolean>): { items: ConfirmedLine[]; problems: DraftProblem[] } {
  const items: ConfirmedLine[] = [];
  const problems: DraftProblem[] = [];
  for (const l of lines) {
    if (!selected[l.lineNo] || l.remaining <= 0) continue;
    const d = drafts[l.lineNo] ?? emptyDraft(l.remaining);
    const q = Number(d.quantity);
    if (!/^\d+$/.test(d.quantity.trim()) || q <= 0 || q > l.remaining) problems.push({ lineNo: l.lineNo, problem: 'quantity' });
    if (!d.barcode && d.skipReason.trim().length < MIN_REASON) problems.push({ lineNo: l.lineNo, problem: 'scan' });
    const lot = d.lotOverride && d.lotOverride !== l.suggestedLot?.lotId ? d.lotOverride : null;
    if (lot && d.lotReason.trim().length < MIN_REASON) problems.push({ lineNo: l.lineNo, problem: 'lotReason' });
    items.push({ lineNo: l.lineNo, quantity: q, barcode: d.barcode, scanSkippedReason: d.barcode ? null : d.skipReason.trim() || null, lotId: lot, lotOverrideReason: lot ? d.lotReason.trim() : null });
  }
  return { items, problems };
}

/** Price shown on the confirm sheet: quantity x tariff unit price; null when any selected line is unpriced (the cashier prices it, never guessed). */
export function totalPrice(review: RxReview, items: ConfirmedLine[]): number | null {
  let total = 0;
  for (const i of items) {
    const p = review.lines.find((l) => l.lineNo === i.lineNo)?.unitPriceXaf;
    if (p == null) return null;
    total += p * i.quantity;
  }
  return total;
}

/** Seconds left in the undo window of a dispensing (0 = closed). */
export function undoSecondsLeft(d: RxDispensing, windowMinutes: number, now: number): number {
  const end = Date.parse(d.occurredAt) + windowMinutes * 60_000;
  return Math.max(0, Math.floor((end - now) / 1000));
}

/** After dispensing, the worklist item may be closed only when the medication has nothing left to supply on this order. */
export function lineFullySupplied(order: RxOrder, medicationId: string | undefined): boolean {
  const lines = order.lines.filter((l) => !medicationId || l.medicationId === medicationId);
  return lines.length > 0 && lines.every((l) => l.quantityOrdered - l.quantityDispensed === 0);
}
