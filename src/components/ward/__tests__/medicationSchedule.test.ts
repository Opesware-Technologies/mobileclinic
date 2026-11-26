/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */
import { describe, it, expect } from 'vitest';
import { buildSchedule } from '../medicationSchedule';
import { progressNoteBody } from '../../../api/progressNotesApi';
import { requestAdmission } from '../../../api/admissionRequestsApi';

const start = new Date('2026-11-26T08:00:00Z');

describe('medication schedule', () => {
  it('BD for 3 days = 6 doses 12 h apart from the first dose', () => {
    const r = buildSchedule({ frequency: 'BD', start, durationDays: 3 });
    expect(r.problem).toBeNull();
    expect(r.times).toHaveLength(6);
    expect(r.times[0]).toBe('2026-11-26T08:00:00.000Z');
    expect(r.times[5]).toBe('2026-11-28T20:00:00.000Z');
  });
  it('q4h for 7 days = 42; STAT = one time; nothing is defaulted', () => {
    expect(buildSchedule({ frequency: 'Q4H', start, durationDays: 7 }).times).toHaveLength(42);
    expect(buildSchedule({ frequency: 'STAT', start }).times).toEqual([start.toISOString()]);
    expect(buildSchedule({ frequency: 'TDS', start, durationDays: null }).problem).toBe('duration');
    expect(buildSchedule({ frequency: '', start, durationDays: 2 }).problem).toBe('frequency');
    expect(buildSchedule({ frequency: 'OD', start: null, durationDays: 2 }).problem).toBe('start');
  });
  // Changed: PRN used to schedule one dose at the start because the server required >= 1 time, which showed an as-needed drug as "due".
  // The server now accepts a PRN order with no time and PRN doses are given on demand, so no time is generated.
  it('PRN generates no scheduled time (no start needed); only fixed times the prescriber added are sent, sorted and de-duplicated', () => {
    expect(buildSchedule({ frequency: 'PRN', start })).toEqual({ times: [], problem: null });
    expect(buildSchedule({ frequency: 'PRN', start: null })).toEqual({ times: [], problem: null });
    const a = new Date('2026-11-27T20:00:00Z'), b = new Date('2026-11-27T08:00:00Z');
    expect(buildSchedule({ frequency: 'PRN', start: null, fixedTimes: [a, b, new Date(a)] }).times).toEqual([b.toISOString(), a.toISOString()]);
    expect(buildSchedule({ frequency: 'PRN', start: null, fixedTimes: [new Date('nope')] }).problem).toBe('fixed_time');
  });
  it('more than 200 doses is refused (server limit)', () => {
    expect(buildSchedule({ frequency: 'Q4H', start, durationDays: 40 }).problem).toBe('too_many');
  });
});

describe('progress note body and admission request', () => {
  it('needs at least one section; blanks are sent as null', () => {
    expect(progressNoteBody('p1', 'ward_round', { subjective: ' ' })).toBeNull();
    expect(progressNoteBody('p1', 'ward_round', { plan: ' IV fluids ' })).toEqual({ patientId: 'p1', template: 'ward_round', subjective: null, objective: null, assessment: null, plan: 'IV fluids' });
  });
  it('requestAdmission posts patient, diagnosis and ward category with an Idempotency-Key; priority is not sent', async () => {
    const calls: Array<{ method: string; path: string; body: unknown; headers?: Record<string, string> }> = [];
    const client = { call: async (method: string, path: string, body: unknown, headers?: Record<string, string>) => { calls.push({ method, path, body, headers }); return { id: 'wi-1' }; } } as never;
    const out = await requestAdmission(client, { patientId: 'p1', reason: ' Severe malaria ', priority: 'urgent', wardPreference: 'icu' }, 'key-1');
    expect(out).toEqual({ id: 'wi-1' });
    expect(calls[0]).toMatchObject({ method: 'POST', path: '/api/v1/hospital-operations/admission-requests', body: { patientId: 'p1', provisionalDiagnosis: 'Severe malaria', wardCategory: 'icu' }, headers: { 'Idempotency-Key': 'key-1' } });
    await expect(requestAdmission(client, { patientId: 'p1', reason: '' })).rejects.toThrow();
  });
});
