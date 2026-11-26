/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Operating theatre board: server case status mapping, the WHO checklist from the checklist form records, room grouping, the
 * offline/sandbox list (theatre-room bookings and sample cases), day selection and EN/FR labels.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import { cleanup, render, screen, fireEvent, within } from '@testing-library/react';
import {
  OperatingTheatreBoard, fromServer, serverCaseStatus, phase, groupByRoom, checklistGap, fromBookings, isTheatreRoom, localDay, type TheatreCase,
} from '../OperatingTheatreBoard';
import type { ClinicalRow } from '../../api/clinicalApi';
import { offlineDb } from '../../db/offlineSqlEngine';
import { setDemoSeedOverride } from '../../db/demoMode';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page } from './apiMock';

const row = (over: Partial<ClinicalRow>): ClinicalRow => ({
  id: 'c1', kind: 'theatre_case', status: 'booked', patientId: 'p-1', facilityId: null, answers: {}, notes: null, version: 1, signatories: [], ...over,
});
const SAMPLE_DAY_NOW = Date.parse('2026-11-12T09:00:00Z');

describe('theatre board model', () => {
  it('maps the server flow onto the board status', () => {
    expect(serverCaseStatus(row({ status: 'booked' }))).toBe('scheduled');
    expect(serverCaseStatus(row({ status: 'pre_op' }))).toBe('pre_op');
    expect(serverCaseStatus(row({ status: 'safety_checklist' }))).toBe('in_theatre');
    expect(serverCaseStatus(row({ status: 'operation' }))).toBe('in_theatre');
    expect(serverCaseStatus(row({ status: 'pacu' }))).toBe('recovery');
    expect(serverCaseStatus(row({ status: 'transferred' }))).toBe('done');
    expect(serverCaseStatus(row({ status: 'booked', answers: { cancelled: true } }))).toBe('cancelled');
  });

  it('reads checklist phases only from what was recorded', () => {
    expect(phase(true)).toBe(true);
    expect(phase('2026-11-26T08:00:00Z')).toBe(true);
    expect(phase({ completed: false })).toBe(false);
    expect(phase(undefined)).toBeNull();
    expect(phase('maybe')).toBeNull();
  });

  it('joins the WHO checklist record of the case (by reference) and keeps case details from the answers', () => {
    const [c] = fromServer(
      [row({ id: 'case-1', reference: 'SURG-1', status: 'operation', answers: { room: 'OR 2', procedure: 'Appendicectomy', surgeon: 'Dr S', anaesthetist: 'Dr A', scheduledAt: '2026-11-26T08:00:00Z' } })],
      [row({ id: 'f1', kind: 'who_surgical_safety_checklist', reference: 'SURG-1', answers: { signIn: true, timeOut: '2026-11-26T08:20:00Z' } })],
      new Map([['p-1', 'Named Patient']]),
    );
    expect(c).toMatchObject({ room: 'OR 2', procedure: 'Appendicectomy', surgeon: 'Dr S', anaesthetist: 'Dr A', status: 'in_theatre', patientName: 'Named Patient', caseCode: 'SURG-1' });
    expect(c.checklist).toEqual({ signIn: true, timeOut: true, signOut: null });
    expect(checklistGap(c)).toBe(false);
    expect(checklistGap({ ...c, status: 'recovery' })).toBe(true);
  });

  it('groups by room, cases without a room last, each sorted by start time', () => {
    const base: TheatreCase = { id: '', caseCode: null, room: null, patientId: null, patientName: '', procedure: null, surgeon: null, anaesthetist: null, status: 'scheduled', scheduledAt: null, checklist: { signIn: null, timeOut: null, signOut: null } };
    const g = groupByRoom([
      { ...base, id: 'a', room: 'OR 2', scheduledAt: '2026-11-26T10:00:00Z' },
      { ...base, id: 'b', room: null },
      { ...base, id: 'c', room: 'OR 1' },
      { ...base, id: 'd', room: 'OR 2', scheduledAt: '2026-11-26T08:00:00Z' },
    ]);
    expect(g.map((x) => [x.room, x.cases.map((c) => c.id)])).toEqual([['OR 1', ['c']], ['OR 2', ['d', 'a']], [null, ['b']]]);
  });

  it('offline: only theatre-room bookings become cases', () => {
    expect(isTheatreRoom({ name: 'Bloc opératoire 1', category: 'room', location: '' })).toBe(true);
    expect(isTheatreRoom({ name: 'Consult room 3', category: 'room', location: 'OPD' })).toBe(false);
    const cases = fromBookings(
      [{ id: 'r1', name: 'Theatre 1', category: 'room', description: '', status: 'available', location: 'Surgical block' }, { id: 'r2', name: 'Ultrasound', category: 'equipment', description: '', status: 'available', location: '' }],
      [{ id: 'b1', resourceId: 'r1', purpose: 'Hernia repair', startTime: '2026-11-26T08:00:00Z', endTime: '2026-11-26T09:00:00Z', bookedBy: 'Dr B', status: 'confirmed' },
        { id: 'b2', resourceId: 'r2', purpose: 'Scan', startTime: '2026-11-26T08:00:00Z', endTime: '2026-11-26T09:00:00Z', bookedBy: 'Dr B', status: 'confirmed' }],
      new Map(),
    );
    expect(cases.map((c) => [c.room, c.procedure, c.status])).toEqual([['Theatre 1', 'Hernia repair', 'scheduled']]);
  });
});

describe('OperatingTheatreBoard screen', () => {
  beforeEach(() => { window.localStorage.clear(); });
  afterEach(() => { cleanup(); setDemoSeedOverride(null); configureApiRuntime(null); });

  it('sandbox: the sample case appears on its day, grouped by room, with the WHO checklist', () => {
    setDemoSeedOverride(true);
    offlineDb.resetToDefault();
    render(<OperatingTheatreBoard language="en" roles={['clinician']} now={SAMPLE_DAY_NOW} />);
    const room = screen.getAllByTestId('ot-room').find((r) => within(r).queryByText('Samuel Osei'))!;
    expect(within(room).getByText('BLOC-OP-01 (Orthopédie)')).toBeInTheDocument();
    expect(within(room).getByText('Recovery')).toBeInTheDocument();
    expect(within(room).getByTestId('who-checklist').textContent).toContain('Time out');
  });

  it('an empty day offers to open the nearest day with cases', () => {
    setDemoSeedOverride(true);
    offlineDb.resetToDefault();
    render(<OperatingTheatreBoard language="en" roles={['clinician']} now={Date.parse('2026-11-01T09:00:00Z')} />);
    expect(screen.getByText('No case on the list for this day')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /^Open 2026-11-/ }));
    expect(screen.getAllByTestId('ot-row').length).toBeGreaterThan(0);
  });

  it('French labels', () => {
    setDemoSeedOverride(true);
    offlineDb.resetToDefault();
    render(<OperatingTheatreBoard language="fr" roles={['admin']} now={SAMPLE_DAY_NOW} />);
    expect(screen.getByRole('heading', { name: 'Bloc opératoire' })).toBeInTheDocument();
    expect(screen.getByText('Check-lists OMS complètes')).toBeInTheDocument();
    expect(screen.getAllByText('Anesthésiste').length).toBeGreaterThan(0);
  });

  it('api.theatre ON: cases and WHO checklist records come from the server', async () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    const day = localDay(new Date(SAMPLE_DAY_NOW).toISOString())!;
    const reqs = installMockApi({ theatre: true }, {
      'GET /api/v1/inpatient-acute/theatre/cases': () => page([
        { id: 'case-9', kind: 'theatre_case', status: 'pre_op', reference: 'OT-9', patientId: 'p-1', answers: { patientName: 'Server Case', room: 'Main OR', procedure: 'Caesarean section', scheduledAt: `${day}T10:00:00` }, version: 1 },
      ]),
      'GET /api/v1/inpatient-acute/theatre/form-records': () => page([
        { id: 'f9', kind: 'who_surgical_safety_checklist', reference: 'OT-9', patientId: 'p-1', answers: { signIn: true }, version: 1 },
      ]),
    });
    render(<OperatingTheatreBoard language="en" roles={['clinician']} now={SAMPLE_DAY_NOW} />);
    expect(await screen.findByText('Server Case')).toBeInTheDocument();
    expect(screen.getByText('Caesarean section')).toBeInTheDocument();
    expect(within(screen.getByTestId('ot-row')).getByText('In pre-op')).toBeInTheDocument();
    expect(reqs.some((r) => r.path.includes('kind=who_surgical_safety_checklist'))).toBe(true);
  });
});
