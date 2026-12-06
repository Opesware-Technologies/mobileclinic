/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Procurement / equipment / cold-chain helpers: flows mirror the server catalogue, reorder suggestions, due dates, fridge range,
 * and the device-local store (only the next status, never skipped).
 */
import { describe, it, expect, beforeEach, vi, afterEach } from 'vitest';
import {
  FORM_FLOWS, initialStatus, nextStatus, reorderSuggestions, dueState, fridgeState, latestByFridge,
  createLocal, advanceLocal, readLocal, localKey,
} from '../opsRecords';
import { getRegisterModule } from '../../api/registerApi';

describe('flows', () => {
  it('every flow status exists in the server contract of its module', () => {
    const proc = getRegisterModule('inventory_procurement')!;
    const bio = getRegisterModule('biomedical_equipment')!;
    for (const s of [...FORM_FLOWS.requisition, ...FORM_FLOWS.purchase_order]) expect(proc.statuses, s).toContain(s);
    for (const s of FORM_FLOWS.breakdown_ticket) expect(bio.statuses, s).toContain(s);
    expect(proc.forms).toEqual(expect.arrayContaining(['requisition', 'supplier_record']));
    expect(bio.forms).toEqual(expect.arrayContaining(['equipment_registry_record', 'breakdown_ticket']));
    expect(getRegisterModule('immunisation_cold_chain')!.forms).toContain('fridge_temperature_log');
  });

  it('one step at a time; plain forms have none', () => {
    expect(initialStatus('requisition')).toBe('requested');
    expect(initialStatus('supplier_record')).toBe('recorded');
    expect(nextStatus('requisition', 'requested')).toBe('approved');
    expect(nextStatus('requisition', 'ordered')).toBe('goods_received');
    expect(nextStatus('requisition', 'goods_received')).toBeNull();
    expect(nextStatus('supplier_record', 'recorded')).toBeNull();
  });
});

describe('reorderSuggestions', () => {
  it('items at or below minimum, topped up to twice the minimum, most urgent first; lots of one product are summed', () => {
    const s = reorderSuggestions([
      { id: 'a', name: 'Amoxicillin 500mg', stockQuantity: 40, minThreshold: 50, unit: 'caps' },
      { id: 'b', name: 'Paracetamol', stockQuantity: 0, minThreshold: 100 },
      { id: 'c', name: 'ORS', stockQuantity: 500, minThreshold: 100 },
      { id: 'd', name: 'No minimum', stockQuantity: 0, minThreshold: 0 },
      { id: 'e1', name: 'Artemether', stockQuantity: 20, minThreshold: 60 },
      { id: 'e2', name: 'artemether ', stockQuantity: 50, minThreshold: 60 },
    ]);
    expect(s.map((x) => x.name)).toEqual(['Paracetamol', 'Amoxicillin 500mg']);
    expect(s[0]).toMatchObject({ suggestedQuantity: 200, outOfStock: true });
    expect(s[1]).toMatchObject({ stock: 40, minimum: 50, suggestedQuantity: 60, unit: 'caps', outOfStock: false });
  });
});

describe('dueState and fridgeState', () => {
  const today = new Date(2026, 10, 26);
  it('overdue / due within 30 days / planned / not set', () => {
    expect(dueState('2026-11-25', today)).toBe('overdue');
    expect(dueState('2026-11-26', today)).toBe('due_soon');
    expect(dueState('2026-12-26', today)).toBe('due_soon');
    expect(dueState('2027-01-30', today)).toBe('ok');
    expect(dueState('', today)).toBe('unknown');
    expect(dueState('soon', today)).toBe('unknown');
  });

  it('2-8 degrees C inclusive is in range', () => {
    expect(fridgeState(2)).toBe('ok');
    expect(fridgeState(8)).toBe('ok');
    expect(fridgeState(1.9)).toBe('low');
    expect(fridgeState(-1)).toBe('low');
    expect(fridgeState(8.1)).toBe('high');
  });

  it('latest reading per fridge', () => {
    const l = latestByFridge([
      { fridge: 'EPI', tempC: 5, at: '2026-11-26T08:00:00Z' },
      { fridge: 'EPI', tempC: 9, at: '2026-11-26T14:00:00Z' },
      { fridge: 'Pharmacy', tempC: 4, at: '2026-11-26T08:00:00Z' },
    ]);
    expect(l).toEqual([{ fridge: 'EPI', tempC: 9, at: '2026-11-26T14:00:00Z' }, { fridge: 'Pharmacy', tempC: 4, at: '2026-11-26T08:00:00Z' }]);
  });
});

describe('local store', () => {
  beforeEach(() => window.localStorage.clear());

  it('creates with the initial status, advances one step and merges data, per facility scope', () => {
    const r = createLocal('inventory_procurement', 'fac-1', 'requisition', 'Gloves', { quantity: 10 });
    expect(r.status).toBe('requested');
    expect(readLocal('inventory_procurement', 'fac-2')).toEqual([]);
    const a = advanceLocal('inventory_procurement', 'fac-1', r.id, 'approved');
    expect(a).toMatchObject({ status: 'approved', version: 2 });
    expect(() => advanceLocal('inventory_procurement', 'fac-1', r.id, 'goods_received')).toThrow();
    advanceLocal('inventory_procurement', 'fac-1', r.id, 'quoted');
    const o = advanceLocal('inventory_procurement', 'fac-1', r.id, 'ordered', { poReference: 'PO-1' });
    expect(o.data).toEqual({ quantity: 10, poReference: 'PO-1' });
    expect(readLocal('inventory_procurement', 'fac-1')[0].status).toBe('ordered');
  });

  it('a corrupt store reads as empty', () => {
    window.localStorage.setItem('medicabria.ops.v1.biomedical_equipment.x', '{bad');
    expect(readLocal('biomedical_equipment', 'x')).toEqual([]);
  });
});

describe('recovering a device register write', () => {
  const module = 'inventory_procurement';
  const facility = 'synthetic-clinic';
  afterEach(() => vi.restoreAllMocks());
  beforeEach(() => window.localStorage.clear());

  it('retains the ordered item and reports refused receipt until a retry succeeds', () => {
    const row = createLocal(module, facility, 'requisition', 'Gloves', {});
    for (const status of ['approved', 'quoted', 'ordered']) {
      advanceLocal(module, facility, row.id, status);
    }
    const refused = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('Storage full', 'QuotaExceededError');
    });
    expect(() => advanceLocal(module, facility, row.id, 'goods_received')).toThrow();
    expect(() => createLocal(module, facility, 'requisition', 'Masks', {})).toThrow();
    expect(readLocal(module, facility)).toMatchObject([{ status: 'ordered', version: 4 }]);
    refused.mockRestore();
    advanceLocal(module, facility, row.id, 'goods_received');
    expect(readLocal(module, facility)).toMatchObject([{ id: row.id, status: 'goods_received', version: 5 }]);
    expect(readLocal(module, 'other-facility')).toEqual([]);
  });

  it.each(['broken', '{}', '[null]'])('preserves unreadable original data', raw => {
    const key = localKey(module, facility);
    window.localStorage.setItem(key, raw);
    expect(() => createLocal(module, facility, 'requisition', 'Masks', {})).toThrow();
    expect(window.localStorage.getItem(key)).toBe(raw);
  });

  it('refuses to overwrite a register when device reads are blocked', () => {
    const write = vi.spyOn(Storage.prototype, 'setItem');
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('Read denied'); });
    expect(() => createLocal(module, facility, 'requisition', 'Masks', {})).toThrow();
    expect(write).not.toHaveBeenCalled();
  });
});
