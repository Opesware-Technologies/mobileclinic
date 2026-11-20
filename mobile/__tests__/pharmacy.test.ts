import { pharmacyPaths } from '../src/pharmacy/api';
import { canDispense, canVerify, lineFullySupplied, missingOverrides, normaliseBarcode, orderForItem, scanMatches, severityTone, totalPrice, undoSecondsLeft, validateDrafts } from '../src/pharmacy/logic';
import { pen, pfr } from '../src/pharmacy/strings';
import type { RxOrder, RxReview, RxReviewLine } from '../src/pharmacy/types';

const line = (lineNo: number, med: string, ordered: number, dispensed = 0) => ({ lineNo, medicationId: med, medicationName: `Drug ${med} (synthetic)`, dosage: '1 tab', frequency: 'BD', durationDays: 5, quantityOrdered: ordered, quantityDispensed: dispensed, quantityReturned: 0, instructions: '' });
const order = (id: string, state: string, lines = [line(0, 'm1', 10)]): RxOrder => ({ id, facilityId: 'f', patientId: 'p', encounterId: 'e', state, verifiedBy: null, verifiedAt: null, version: 3, lines });
const rl = (lineNo: number, remaining: number, extra: Partial<RxReviewLine> = {}): RxReviewLine => ({ lineNo, itemName: 'X', unit: 'tab', remaining, suggestedLot: { lotId: 'L1', batchNumber: 'B1', expiryDate: '2027-01-01', onHand: 50 }, usableLots: 1, unitPriceXaf: 100, barcodes: ['5012345678900'], drugCodes: [], ...extra });

describe('pharmacy verification and dispense rules (C-14)', () => {
  test('picks the actionable order of the consultation that holds the medication', () => {
    const o = orderForItem([order('a', 'dispensed'), order('b', 'cancelled'), order('c', 'ordered'), order('d', 'ordered', [line(0, 'other', 1)])], 'm1');
    expect(o?.id).toBe('c');
    expect(orderForItem([], 'm1')).toBeNull();
    expect(canVerify(order('x', 'ordered'))).toBe(true);
    expect(canDispense(order('x', 'ordered'))).toBe(false);
    expect(canDispense(order('x', 'partially_dispensed'))).toBe(true);
  });

  test('every alert that needs an override needs a reason of 5+ characters', () => {
    const alerts = [{ key: 'k1', type: 'interaction', severity: 'major', message: 'm', overrideRequired: true }, { key: 'k2', type: 'note', severity: 'minor', message: 'm', overrideRequired: false }];
    expect(missingOverrides(alerts, {})).toEqual(['k1']);
    expect(missingOverrides(alerts, { k1: 'ok' })).toEqual(['k1']);
    expect(missingOverrides(alerts, { k1: 'benefit outweighs risk' })).toEqual([]);
    expect(severityTone('contraindicated')).toBe('critical');
    expect(severityTone('moderate')).toBe('warning');
  });

  test('scan check: normalises GS1 prefix and compares with the registered barcodes', () => {
    expect(normaliseBarcode(']E05012345678900')).toBe('5012345678900');
    expect(scanMatches(rl(0, 5), '5012345678900')).toBe(true);
    expect(scanMatches(rl(0, 5), '999')).toBe(false);
    expect(scanMatches(rl(0, 5, { barcodes: [] }), '999')).toBeNull();
  });

  test('partial dispense is allowed; over-dispense, missing scan and a non-FEFO lot without reason are refused', () => {
    const lines = [rl(0, 10), rl(1, 4)];
    const ok = validateDrafts(lines, { 0: { quantity: '3', barcode: '5012345678900', skipReason: '', lotOverride: null, lotReason: '' } }, { 0: true });
    expect(ok.problems).toEqual([]);
    expect(ok.items).toEqual([{ lineNo: 0, quantity: 3, barcode: '5012345678900', scanSkippedReason: null, lotId: null, lotOverrideReason: null }]);
    const bad = validateDrafts(lines, { 1: { quantity: '5', barcode: null, skipReason: '', lotOverride: 'L9', lotReason: '' } }, { 1: true });
    expect(bad.problems.map((x) => x.problem).sort()).toEqual(['lotReason', 'quantity', 'scan']);
    const skipped = validateDrafts(lines, { 1: { quantity: '4', barcode: null, skipReason: 'label damaged', lotOverride: null, lotReason: '' } }, { 1: true });
    expect(skipped.items[0]!.scanSkippedReason).toBe('label damaged');
  });

  test('confirm-sheet price is quantity x tariff, or unpriced (never guessed)', () => {
    const review = { lines: [rl(0, 10), rl(1, 4, { unitPriceXaf: null })] } as unknown as RxReview;
    expect(totalPrice(review, [{ lineNo: 0, quantity: 3, barcode: null, scanSkippedReason: 'x', lotId: null, lotOverrideReason: null }])).toBe(300);
    expect(totalPrice(review, [{ lineNo: 1, quantity: 1, barcode: null, scanSkippedReason: 'x', lotId: null, lotOverrideReason: null }])).toBeNull();
  });

  test('undo countdown and worklist closing only when nothing is left', () => {
    const t0 = Date.parse('2026-01-01T10:00:00Z');
    const d = { id: 'd', orderId: 'o', lineNo: 0, kind: 'dispense', quantity: 2, requested: 2, lotId: 'L1', billingRef: null, reason: null, actor: 'u', occurredAt: '2026-01-01T10:00:00Z' };
    expect(undoSecondsLeft(d, 10, t0 + 60_000)).toBe(540);
    expect(undoSecondsLeft(d, 10, t0 + 11 * 60_000)).toBe(0);
    expect(lineFullySupplied(order('o', 'dispensed', [line(0, 'm1', 10, 10)]), 'm1')).toBe(true);
    expect(lineFullySupplied(order('o', 'partially_dispensed', [line(0, 'm1', 10, 4)]), 'm1')).toBe(false);
  });

  test('paths and EN/FR strings', () => {
    expect(pharmacyPaths.void('o 1', 'd/2')).toBe('/api/v1/orders-medication/prescription-orders/o%201/dispensings/d%2F2/void');
    expect(pharmacyPaths.confirmed('o')).toMatch(/confirmed-dispensings$/);
    for (const k of Object.keys(pen) as (keyof typeof pen)[]) expect(pfr[k]?.length).toBeGreaterThan(0);
  });
});
