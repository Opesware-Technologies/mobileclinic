/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ED tracking board: triage-scale mapping, server visits (admin/clinician), queue tickets for the triage nurse, the offline/sandbox board,
 * the total and by-colour header, filters, and EN/FR labels.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import {
  EmergencyDepartmentBoard, toAcuity, fromVisit, fromTicket, offlineBoard, formatDuration, overTarget, isEdServicePoint, type EdPatient,
} from '../EmergencyDepartmentBoard';
import type { ClinicalRow } from '../../api/clinicalApi';
import { offlineDb } from '../../db/offlineSqlEngine';
import { setDemoSeedOverride } from '../../db/demoMode';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, page } from './apiMock';

const NOW = Date.parse('2026-11-26T12:00:00Z');
const row = (over: Partial<ClinicalRow>): ClinicalRow => ({
  id: 'v1', kind: 'emergency_visit', status: 'arrival', patientId: 'p-1', facilityId: null, answers: {}, notes: null, version: 1, signatories: [], ...over,
});

describe('ED board model', () => {
  it('maps recorded triage values onto the five colours and leaves unknown values untriaged', () => {
    expect(toAcuity('red')).toBe(1);
    expect(toAcuity('Very urgent')).toBe(2);
    expect(toAcuity(3)).toBe(3);
    expect(toAcuity('routine')).toBe(4);
    expect(toAcuity('blue')).toBe(5);
    expect(toAcuity('purple')).toBe(0);
    expect(toAcuity(undefined)).toBe(0);
  });

  it('keeps the server status and reads bay, clinician and arrival from the visit answers', () => {
    const p = fromVisit(row({ status: 'treatment', answers: { triageCategory: 'orange', bay: 'RESUS-1', clinician: 'Dr A', arrivedAt: '2026-11-26T11:00:00Z', awaitingResults: true, patientName: 'Ama B' } }));
    expect(p).toMatchObject({ acuity: 2, location: 'RESUS-1', clinician: 'Dr A', status: 'awaiting_results', patientName: 'Ama B' });
    expect(fromVisit(row({ status: 'triage' })).status).toBe('waiting');
    expect(fromVisit(row({ status: 'bay' })).status).toBe('in_treatment');
    expect(fromVisit(row({ status: 'disposition', outcome: 'admit' }))).toMatchObject({ status: 'disposition', outcome: 'admit' });
    // nothing recorded = nothing invented
    expect(fromVisit(row({}))).toMatchObject({ acuity: 0, location: null, clinician: null, arrivedAt: null });
  });

  it('turns ED queue tickets into board rows and drops exited tickets', () => {
    expect(isEdServicePoint('ED-TRIAGE')).toBe(true);
    expect(isEdServicePoint('URGENCES')).toBe(true);
    expect(isEdServicePoint('PHARMACY')).toBe(false);
    const p = fromTicket({ id: 't1', status: 'waiting', waitMinutes: 30, servicePointCode: 'ED-TRIAGE', label: 'A-012' }, NOW)!;
    expect(p).toMatchObject({ status: 'waiting', patientName: 'A-012', location: 'ED-TRIAGE', arrivedAt: '2026-11-26T11:30:00.000Z' });
    // A queue ticket has no triage field: never a colour guessed from it.
    expect(fromTicket({ id: 't3', status: 'waiting', servicePointCode: 'ED', priority: 'red' } as never, NOW)!.acuity).toBe(0);
    expect(fromTicket({ id: 't2', status: 'exited' }, NOW)).toBeNull();
  });

  it('offline board: waiting queue plus bays, a pending lab order means awaiting results', () => {
    const list = offlineBoard({
      queue: [{ id: 'pc', patientId: 'p-9', patientName: 'Queue Person', triageAcuity: 'urgent', createdAt: '2026-11-26T11:50:00Z', reasonForVisit: 'Fever' }],
      bays: [{ id: 'b', bayCode: 'ED-BAY-1', patientId: 'p-8', patientName: 'Bay Person', acuityLevel: 2, news2Score: 5, sepsisScreeningPositive: false, chiefComplaint: 'Chest pain', assignedNurse: 'RN X', codeBlueActive: false, status: 'occupied', updatedAt: '2026-11-26T10:00:00Z' }],
      labOrders: [{ patientId: 'p-8', status: 'pending', requestedAt: '2026-11-26T10:30:00Z' } as never],
    });
    expect(list.map((p) => [p.patientName, p.status, p.acuity])).toEqual([['Bay Person', 'awaiting_results', 2], ['Queue Person', 'waiting', 3]]);
  });

  it('formats time since arrival and flags waits over the colour target', () => {
    expect(formatDuration(45, 'en')).toBe('45 min');
    expect(formatDuration(125, 'en')).toBe('2 h 05');
    expect(formatDuration(60 * 24 * 2 + 60, 'fr')).toBe('2 j 1 h');
    expect(formatDuration(null, 'fr')).toBe('Non renseigné');
    const p: EdPatient = { id: 'x', patientId: null, patientName: 'x', acuity: 2, arrivedAt: '2026-11-26T11:40:00Z', location: null, clinician: null, status: 'waiting', complaint: null, outcome: null };
    expect(overTarget(p, NOW)).toBe(true);
    expect(overTarget({ ...p, acuity: 4 }, NOW)).toBe(false);
    expect(overTarget({ ...p, status: 'in_treatment' }, NOW)).toBe(false);
  });
});

describe('EmergencyDepartmentBoard screen', () => {
  beforeEach(() => { window.localStorage.clear(); });
  afterEach(() => { cleanup(); setDemoSeedOverride(null); configureApiRuntime(null); vi.restoreAllMocks(); });

  it('sandbox: shows the offline queue and sample bays with the total and by-colour header', () => {
    setDemoSeedOverride(true);
    offlineDb.resetToDefault();
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} />);
    const rows = screen.getAllByTestId('ed-row');
    expect(rows.length).toBeGreaterThanOrEqual(3);
    expect(within(screen.getByTestId('ed-total')).getByText(String(rows.length))).toBeInTheDocument();
    // sicker first: the first row is red
    expect(within(rows[0]).getByTestId('acuity-1')).toBeInTheDocument();
    // The colour filter is the shared Segmented control (one tab per colour, with its count).
    fireEvent.click(screen.getByRole('tab', { name: /Red: immediate/ }));
    expect(screen.getAllByTestId('ed-row').every((r) => within(r).queryByTestId('acuity-1'))).toBe(true);
    fireEvent.click(screen.getByRole('tab', { name: /All colours/ }));
    expect(screen.getAllByTestId('ed-row')).toHaveLength(rows.length);
    fireEvent.click(screen.getByRole('tab', { name: /Waiting/ }));
    expect(screen.getAllByTestId('ed-row').every((r) => within(r).queryByText('Waiting'))).toBe(true);
  });

  it('French labels', () => {
    setDemoSeedOverride(true);
    offlineDb.resetToDefault();
    render(<EmergencyDepartmentBoard language="fr" roles={['triage_nurse']} now={NOW} />);
    expect(screen.getByRole('heading', { name: 'Service des urgences' })).toBeInTheDocument();
    expect(screen.getByText('Patients aux urgences')).toBeInTheDocument();
    expect(screen.getByText('Depuis l’arrivée')).toBeInTheDocument();
  });

  it('connected tenant without demo data: an empty board, never sample patients', () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    // a real tenant's device holds no sample triage queue; the sample ED bays must not appear either
    vi.spyOn(offlineDb, 'getPreconsultQueue').mockReturnValue([]);
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} />);
    expect(screen.getByText('No patient in the emergency department')).toBeInTheDocument();
    expect(screen.queryByText('Amara Kante')).toBeNull();
  });

  it('api.emergency ON: a clinician sees the server ED visits', async () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    const reqs = installMockApi({ emergency: true, outpatient_clinical: true }, {
      'GET /api/v1/outpatient-clinical/emergency/visits': () => page([
        { id: 'v1', kind: 'emergency_visit', status: 'treatment', patientId: 'p-1', answers: { patientName: 'Server Patient', triageCategory: 'red', bay: 'RESUS-2', clinician: 'Dr Server' }, version: 1 },
      ]),
    });
    render(<EmergencyDepartmentBoard language="en" roles={['clinician']} now={NOW} />);
    expect(await screen.findByText('Server Patient')).toBeInTheDocument();
    expect(screen.getByText('RESUS-2')).toBeInTheDocument();
    expect(screen.getByText('Dr Server')).toBeInTheDocument();
    expect(reqs.some((r) => r.path.includes('/patient-queue/tickets'))).toBe(false);
  });

  it('triage nurse: reads the ED visits like a clinician (triage colour and clinician shown), rows open the quick view', async () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    const reqs = installMockApi({ emergency: true, outpatient_clinical: true }, {
      'GET /api/v1/outpatient-clinical/emergency/visits': () => page([
        { id: 'v1', kind: 'emergency_visit', status: 'triage', patientId: 'p-7', answers: { patientName: 'Nurse View', triageCategory: 'orange', clinician: 'Dr Server' }, version: 1 },
      ]),
    });
    const onQuickView = vi.fn();
    render(<EmergencyDepartmentBoard language="en" roles={['triage_nurse']} now={NOW} onQuickView={onQuickView} />);
    const name = await screen.findByText('Nurse View');
    const row = name.closest('tr')!;
    expect(within(row).getByTestId('acuity-2')).toBeInTheDocument();
    expect(within(row).getByText('Dr Server')).toBeInTheDocument();
    fireEvent.click(within(row).getByTestId('ed-row-open'));
    expect(onQuickView).toHaveBeenCalledWith(expect.objectContaining({ kind: 'patient', id: 'p-7', title: 'Nurse View' }));
    expect(reqs.some((r) => r.path.includes('/patient-queue/tickets'))).toBe(false);
  });

  it('a role that may not read ED visits reads the ED queue tickets instead (no triage colour invented)', async () => {
    setDemoSeedOverride(false);
    offlineDb.resetToDefault();
    const reqs = installMockApi({ emergency: true, outpatient_clinical: true }, {
      'GET /api/v1/outpatient-clinical/patient-queue/tickets': () => page([
        { id: 't1', label: 'ED-007', status: 'waiting', servicePointCode: 'ED-TRIAGE', waitMinutes: 12, version: 1 },
        { id: 't2', label: 'PH-001', status: 'waiting', servicePointCode: 'PHARMACY', waitMinutes: 3, version: 1 },
      ]),
    });
    render(<EmergencyDepartmentBoard language="en" roles={['pharmacist']} now={NOW} />);
    expect(await screen.findByText('ED-007')).toBeInTheDocument();
    expect(screen.queryByText('PH-001')).toBeNull();
    expect(within(screen.getByText('ED-007').closest('tr')!).getByTestId('acuity-0')).toBeInTheDocument();
    await waitFor(() => expect(reqs.some((r) => r.path.includes('/emergency/visits'))).toBe(false));
  });
});
