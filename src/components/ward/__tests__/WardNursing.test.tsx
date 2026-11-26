/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Ward screen as a NURSE (triage_nurse): server role gating (no admit, discharge, mark clean; transfer instead), keyboard-reachable bed cards,
 * NEWS2 escalation (device score + server evaluation), round counter in server mode, fluid balance form records, medication record link,
 * and device-only mode never inventing vitals or authors.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { InpatientWardManager } from '../../InpatientWardManager.tsx';
import { offlineDb } from '../../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../../api/apiRuntime';
import { installMockApi, page } from '../../__tests__/apiMock';

const mockAuth = vi.hoisted(() => ({ role: 'triage_nurse' as string, fullName: 'Nurse Amina' }));
vi.mock('../../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: mockAuth.fullName, role: mockAuth.role }, roles: [mockAuth.role] }) }));

const ward = { id: 'w-api', name: 'API Ward', category: 'general', capacity: 3, version: 1 };
const beds = [
  { id: 'b-1', wardId: 'w-api', label: 'API-BED-1', status: 'available', version: 1 },
  { id: 'b-2', wardId: 'w-api', label: 'API-BED-2', status: 'cleaning', version: 1 },
  { id: 'b-3', wardId: 'w-api', label: 'API-BED-3', status: 'occupied', currentAdmissionId: 'adm-1', version: 1 },
];
const note = { id: 'n0', admissionId: 'adm-1', nurseName: 'Nurse B', observation: 'stable', notedAt: '2026-11-25T08:00:00Z', vitals: { respiratoryRate: 18, spO2Percent: 97, onSupplementalO2: false, systolicBp: 120, heartRate: 80, temperatureC: 37, avpu: 'A' } };

function routes(patientId: string, over: Record<string, (r: any) => { status: number; body: unknown }> = {}) {
  const admission = { id: 'adm-1', patientId, patientName: 'Api Inpatient', wardId: 'w-api', bedId: 'b-3', admittedAt: '2026-11-01T08:00:00Z', admittedBy: 'Dr A', provisionalDiagnosis: 'Malaria', status: 'admitted', version: 7 };
  return {
    'GET /api/v1/inpatient-acute/wards': () => page([ward]),
    'GET /api/v1/inpatient-acute/beds': () => page(beds),
    'GET /api/v1/inpatient-acute/admissions/adm-1/nursing-notes': () => page([note]),
    'GET /api/v1/inpatient-acute/admissions/adm-1/transfers': () => ({ status: 200, body: { items: [] } }),
    'GET /api/v1/inpatient-acute/admissions': () => page([admission]),
    ...over,
  };
}
const set = (label: RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
function fillRound(v: Record<'rr' | 'spo2' | 'o2' | 'sbp' | 'hr' | 'temp' | 'avpu', string>) {
  set(/^Respiratory rate/, v.rr); set(/^SpO2/, v.spo2); set(/^Supplemental oxygen/, v.o2); set(/^Systolic/, v.sbp);
  set(/^Heart rate/, v.hr); set(/^Temperature/, v.temp); set(/^Consciousness/, v.avpu);
}

describe('InpatientWardManager as a nurse', () => {
  beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); mockAuth.role = 'triage_nurse'; mockAuth.fullName = 'Nurse Amina'; });
  afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

  it('server mode: no admit / discharge / mark clean; real round counter and latest NEWS2 on the bed card; transfer posts with If-Match', async () => {
    const adultId = offlineDb.getPatients().find((p) => p.age >= 18)!.id;
    const reqs = installMockApi({ inpatient_acute: true }, routes(adultId, {
      'POST /api/v1/inpatient-acute/admissions/adm-1/transfer': () => ({ status: 200, body: {} }),
    }));
    render(<InpatientWardManager language="en" />);
    expect(await screen.findByText('API-BED-3')).toBeInTheDocument();
    expect(screen.queryByText('Admit patient')).toBeNull();
    expect(screen.queryByText('Discharge')).toBeNull();
    expect(screen.queryByText('Mark clean')).toBeNull();
    // a cleaning bed is not actionable for a nurse; a free bed cannot be admitted
    expect(screen.queryByRole('button', { name: /Mark bed API-BED-2 clean/ })).toBeNull();
    expect(screen.queryByRole('button', { name: /Admit a patient to bed API-BED-1/ })).toBeNull();
    // the occupied bed card is a real button and the counter comes from the server notes
    expect(screen.getByRole('button', { name: /Open nursing rounds for Api Inpatient, bed API-BED-3/ })).toBeInTheDocument();
    expect(await screen.findByText(/1 round/)).toBeInTheDocument();
    expect(screen.getByText('NEWS2 0')).toBeInTheDocument();

    fireEvent.click(screen.getByText('Transfer bed'));
    const dlg = await screen.findByTestId('transfer-dialog');
    fireEvent.change(within(dlg).getByLabelText(/^New bed/), { target: { value: 'b-1' } });
    fireEvent.change(within(dlg).getByLabelText(/^Reason/), { target: { value: 'isolation' } });
    fireEvent.click(within(dlg).getByText('Confirm transfer'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/transfer'))).toBe(true));
    const post = reqs.find((r) => r.path.endsWith('/transfer'))!;
    expect(post.body).toEqual({ toBedId: 'b-1', reason: 'isolation' });
    expect(post.headers['If-Match']).toBe('7');
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
  });

  it('server mode: NEWS2 is shown live, evaluated by the server on save, and the server escalation is shown', async () => {
    const adult = offlineDb.getPatients().find((p) => p.age >= 18)!;
    const reqs = installMockApi({ inpatient_acute: true }, routes(adult.id, {
      'POST /api/v1/inpatient-acute/news2/evaluations': () => ({ status: 200, body: { score: 8, riskLevel: 'high', sepsisScreeningRequired: true, singleParameterRed: true, redParameters: ['respiratoryRate'], parameterScores: {}, triggerCode: 'HIGH', responseConfigured: true, response: { triggerCode: 'HIGH', responder: 'Rapid response team', responseTime: 'immediately', signoffReference: 'x', updatedBy: 'a', updatedAt: '2026-01-01T00:00:00Z', version: 1 }, notice: '', policyVersion: 0, policyLabel: 'default' } }),
      'POST /api/v1/inpatient-acute/admissions/adm-1/nursing-notes': () => ({ status: 201, body: { id: 'n1', admissionId: 'adm-1', observation: 'x', notedAt: '2026-11-26T00:00:00Z' } }),
    }));
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('Rounds'));
    fillRound({ rr: '26', spo2: '93', o2: 'no', sbp: '105', hr: '115', temp: '37', avpu: 'A' });
    const banner = await screen.findByTestId('news2-banner');
    expect(banner).toHaveTextContent('NEWS2 8');
    expect(banner).toHaveTextContent('EMERGENCY RESPONSE');
    expect(banner).toHaveTextContent('calculated on this device');
    set(/^Observation/, 'Breathless');
    fireEvent.click(screen.getByText('Save nursing round'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/nursing-notes') && r.method === 'POST')).toBe(true));
    const ev = reqs.find((r) => r.path.endsWith('/news2/evaluations'))!;
    expect(ev.body).toEqual({ ageYears: adult.age, respiratoryRate: 26, spo2Pct: 93, spo2Scale: 'SCALE_1', onSupplementalO2: false, systolicBp: 105, heartRate: 115, temperatureCelsius: 37, avpu: 'A' });
    const noteBody = reqs.find((r) => r.path.endsWith('/nursing-notes') && r.method === 'POST')!.body;
    expect(noteBody.vitals).toMatchObject({ news2Score: 8, news2Source: 'server' });
    expect(noteBody.nurseName).toBe('Nurse Amina');
    const srv = await screen.findByTestId('news2-banner');
    expect(srv).toHaveTextContent('calculated by the server');
    expect(srv).toHaveTextContent('Rapid response team');
    expect(srv).toHaveTextContent('Screen for sepsis');
  });

  it('server mode: fluid balance entries are nursing form records and the shift total updates', async () => {
    const adultId = offlineDb.getPatients()[0].id;
    let saved: any[] = [];
    const reqs = installMockApi({ inpatient_acute: true }, routes(adultId, {
      'GET /api/v1/inpatient-acute/nursing/form-records': () => page(saved),
      'POST /api/v1/inpatient-acute/nursing/form-records': (r) => {
        const rec = { id: `r${saved.length}`, kind: r.body.kind, patientId: r.body.patientId, reference: r.body.reference, answers: r.body.answers, recordedBy: 'nurse-1', recordedAt: new Date().toISOString(), updatedBy: 'nurse-1', updatedAt: new Date().toISOString(), version: 0 };
        saved = [rec, ...saved];
        return { status: 201, body: rec };
      },
    }));
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('Rounds'));
    fireEvent.click(screen.getByRole('tab', { name: 'Fluid balance' }));
    await screen.findByTestId('fluid-balance');
    set(/^Type/, 'oral'); set(/^Volume/, '250');
    fireEvent.click(screen.getByText('Add entry'));
    await waitFor(() => expect(screen.getByTestId('fluid-balance-total')).toHaveTextContent('+250 mL'));
    const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/nursing/form-records'))!;
    expect(post.body).toMatchObject({ kind: 'intake_output_chart', patientId: adultId, reference: 'adm-1', answers: { direction: 'in', category: 'oral', volumeMl: 250, admissionId: 'adm-1' } });
    expect(post.headers['Idempotency-Key']).toBeTruthy();
  });

  it('medication record opens the eMAR tab through onOpenMar when eMAR is on', async () => {
    installMockApi({ inpatient_acute: true, emar: true }, routes('p-x'));
    const onOpenMar = vi.fn();
    render(<InpatientWardManager language="fr" onOpenMar={onOpenMar} />);
    fireEvent.click(await screen.findByText('Médicaments'));
    expect(onOpenMar).toHaveBeenCalledWith('p-x');
  });

  it('device-only: the round saves exactly what was entered, authored by the signed-in nurse; fluid balance says it needs server mode', async () => {
    installMockApi({ inpatient_acute: false }, {});
    const spy = vi.spyOn(offlineDb, 'addNursingNote');
    const adm = offlineDb.getAdmissions().find((a) => a.status === 'admitted');
    expect(adm).toBeTruthy();
    if (!adm) return;
    render(<InpatientWardManager language="en" />);
    fireEvent.click(screen.getByRole('button', { name: new RegExp(`Open nursing rounds for ${adm.patientName}`) }));
    fillRound({ rr: '22', spo2: '95', o2: 'yes', sbp: '118', hr: '96', temp: '38.4', avpu: 'A' });
    expect(screen.getByTestId('news2-banner')).toHaveTextContent('NEWS2 7');
    set(/^Observation/, 'Febrile');
    fireEvent.click(screen.getByText('Save nursing round'));
    expect(spy).toHaveBeenCalledTimes(1);
    const arg = spy.mock.calls[0][0];
    expect(arg.nurseName).toBe('Nurse Amina');
    expect(arg.interventions).toBe('');
    expect(arg.vitals).toMatchObject({ respiratoryRate: 22, spO2Percent: 95, onSupplementalO2: true, systolicBp: 118, heartRate: 96, temperatureC: 38.4, avpu: 'A' });
    expect((arg.vitals as any).diastolicBp).toBeUndefined();
    fireEvent.click(screen.getByRole('tab', { name: 'Fluid balance' }));
    expect(screen.getByText(/Fluid balance: needs server mode/)).toBeInTheDocument();
    expect(screen.queryByText('Admit patient')).toBeNull();
  });
});
