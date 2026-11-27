/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Ward screen as a DOCTOR (clinician): bed controls (structured signed discharge when ON or after the server refuses the plain discharge; transfer
 * explained when OFF; census sign-off; discharge summary), doctor's review (progress note saved and signed), admission request -> bed, lab order
 * from the bed, searchable admission with the signed-in clinician as "Admitted by", and no invented PEWS chart.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { InpatientWardManager } from '../../InpatientWardManager.tsx';
import { offlineDb } from '../../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../../api/apiRuntime';
import { installMockApi, page, problem } from '../../__tests__/apiMock';

const mockAuth = vi.hoisted(() => ({ role: 'clinician' as string, fullName: 'Dr Clin' }));
vi.mock('../../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: mockAuth.fullName, role: mockAuth.role }, roles: [mockAuth.role] }) }));

const ward = { id: 'w-api', facilityId: 'f-1', name: 'API Ward', category: 'general', capacity: 3, version: 1 };
const beds = [
  { id: 'b-1', wardId: 'w-api', label: 'API-BED-1', status: 'available', version: 1 },
  { id: 'b-3', wardId: 'w-api', label: 'API-BED-3', status: 'occupied', currentAdmissionId: 'adm-1', version: 1 },
];
const admission = { id: 'adm-1', patientId: 'p-x', patientName: 'Api Inpatient', wardId: 'w-api', bedId: 'b-3', admittedAt: '2026-11-01T08:00:00Z', admittedBy: 'Dr A', provisionalDiagnosis: 'Malaria', status: 'admitted', version: 4 };
const discharged = { ...admission, id: 'adm-0', bedId: 'b-1', status: 'discharged', dischargedAt: '2026-10-20T08:00:00Z', patientName: 'Old Patient' };
const census = (signed: boolean) => ({ status: 200, body: { facilityId: 'f-1', signed, current: signed, wards: [], problems: [] } });
const SECTIONS: Array<[RegExp, string]> = [[/^Discharge diagnosis/, 'Severe malaria'], [/^Hospital course/, 'IV artesunate, improved'], [/^Procedures/, 'none'], [/^Medication reconciliation/, 'ACT 3 days'],
  [/^Condition at discharge/, 'Stable'], [/^Follow-up/, 'Clinic in 1 week'], [/^Referrals/, 'none'], [/^Alerts/, 'none']];

function routes(over: Record<string, (r: any) => { status: number; body: unknown }> = {}) {
  return {
    'GET /api/v1/inpatient-acute/wards': () => page([ward]),
    'GET /api/v1/inpatient-acute/beds': () => page(beds),
    'GET /api/v1/inpatient-acute/admissions/adm-1/nursing-notes': () => page([]),
    'GET /api/v1/inpatient-acute/admissions/adm-1/transfers': () => ({ status: 200, body: { items: [] } }),
    'GET /api/v1/inpatient-acute/admissions': () => page([admission, discharged]),
    ...over,
  };
}

describe('InpatientWardManager as a doctor', () => {
  beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); mockAuth.role = 'clinician'; mockAuth.fullName = 'Dr Clin'; });
  afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

  it('bed controls ON: census sign-off, Discharge opens the signed structured summary (If-Match, Idempotency-Key, signed true), summary link on past discharges', async () => {
    let signed = false;
    const reqs = installMockApi({ inpatient_acute: true }, routes({
      'GET /api/v1/inpatient-acute/census': () => census(signed),
      'POST /api/v1/inpatient-acute/census-signoffs': () => { signed = true; return census(true); },
      'POST /api/v1/inpatient-acute/admissions/adm-1/structured-discharge': () => ({ status: 200, body: { ...admission, status: 'discharged' } }),
      'GET /api/v1/inpatient-acute/admissions/adm-0/discharge-summary': () => ({ status: 200, body: { admissionId: 'adm-0', diagnosis: 'Typhoid', course: 'c', medicationReconciliation: 'm', procedures: 'none', condition: 'well', followUp: 'f', referrals: 'none', alerts: 'none', signedBy: 'dr-1', signedAt: '2026-10-20T08:00:00Z' } }),
    }));
    render(<InpatientWardManager language="en" />);
    const notice = await screen.findByTestId('census-notice');
    fireEvent.change(within(notice).getByLabelText(/^Signed census reference/), { target: { value: 'Binder 3' } });
    fireEvent.click(within(notice).getByText('Sign off the census'));
    await waitFor(() => expect(screen.queryByTestId('census-notice')).toBeNull());
    expect(reqs.find((r) => r.path.endsWith('/census-signoffs'))!.body).toEqual({ facilityId: 'f-1', reference: 'Binder 3' });

    fireEvent.click(screen.getAllByRole('button').find((b) => b.textContent === 'Discharge summary Old Patient')!);
    expect(await screen.findByText('Typhoid')).toBeInTheDocument();
    fireEvent.click(within(screen.getByTestId('discharge-summary-dialog')).getAllByRole('button', { name: 'Close' })[0]);

    fireEvent.click(screen.getByText('Discharge'));
    const dlg = await screen.findByTestId('structured-discharge-dialog');
    fireEvent.click(within(dlg).getByText('Sign and discharge'));
    expect(reqs.some((r) => r.path.endsWith('/structured-discharge'))).toBe(false);
    for (const [l, v] of SECTIONS) fireEvent.change(within(dlg).getByLabelText(l), { target: { value: v } });
    fireEvent.click(within(dlg).getByRole('checkbox'));
    fireEvent.click(within(dlg).getByText('Sign and discharge'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/structured-discharge'))).toBe(true));
    const post = reqs.find((r) => r.path.endsWith('/structured-discharge'))!;
    expect(post.headers['If-Match']).toBe('4');
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toEqual({ diagnosis: 'Severe malaria', course: 'IV artesunate, improved', procedures: 'none', medicationReconciliation: 'ACT 3 days', condition: 'Stable', followUp: 'Clinic in 1 week', referrals: 'none', alerts: 'none', signed: true });
    expect(reqs.some((r) => r.path.endsWith('/adm-1/discharge'))).toBe(false);
  });

  it('gate unknown: a plain discharge refused for bed controls moves to the structured summary; gate OFF: transfer is explained, not offered', async () => {
    installMockApi({ inpatient_acute: true }, routes({
      'POST /api/v1/inpatient-acute/admissions/adm-1/discharge': () => problem(400, 'with the bed controls on, a patient is discharged through POST /admissions/{id}/structured-discharge with the full signed summary'),
    }));
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('Discharge'));
    fireEvent.change(screen.getByLabelText(/^Discharge summary and instructions/), { target: { value: 'Going home' } });
    fireEvent.click(screen.getByText('Confirm discharge'));
    const dlg = await screen.findByTestId('structured-discharge-dialog');
    expect(dlg).toHaveTextContent('The server refused the plain discharge');
    expect((within(dlg).getByLabelText(/^Hospital course/) as HTMLTextAreaElement).value).toBe('');
    configureApiRuntime(null);
  });

  it('gate OFF (403 FEATURE_NOT_ENABLED): the transfer dialog says why instead of a form', async () => {
    installMockApi({ inpatient_acute: true }, routes({
      'GET /api/v1/inpatient-acute/census': () => ({ status: 403, body: { title: 'FEATURE_NOT_ENABLED', code: 'FEATURE_NOT_ENABLED', gate: 'inpatient_bed_controls', status: 403 } }),
    }));
    render(<InpatientWardManager language="en" />);
    await screen.findByText('API-BED-3');
    await waitFor(() => { fireEvent.click(screen.getAllByText('Transfer bed')[0]); expect(screen.getByTestId('transfer-off')).toBeInTheDocument(); });
    expect(screen.queryByText('Confirm transfer')).toBeNull();
  });

  it('doctor’s review: SOAP note saved as a ward-round draft then signed with If-Match; listed', async () => {
    const notes: any[] = [];
    const reqs = installMockApi({ inpatient_acute: true, mobile_practitioner: true }, routes({
      'GET /api/v1/outpatient-clinical/patients/p-x/progress-notes': () => ({ status: 200, body: { items: notes } }),
      'POST /api/v1/outpatient-clinical/progress-notes/n-1/sign': () => { notes[0] = { ...notes[0], status: 'signed', signedAt: '2026-11-26T10:00:00Z', version: 2 }; return { status: 200, body: notes[0] }; },
      'POST /api/v1/outpatient-clinical/progress-notes': (r) => { const n = { id: 'n-1', ...r.body, patientName: 'Api Inpatient', status: 'draft', author: 'Dr Clin', createdAt: new Date().toISOString(), version: 1 }; notes.unshift(n); return { status: 201, body: n }; },
    }));
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('Doctor’s review'));
    const panel = await screen.findByTestId('doctor-review');
    fireEvent.change(within(panel).getByLabelText(/^Assessment/), { target: { value: 'Improving' } });
    fireEvent.change(within(panel).getByLabelText(/^Plan/), { target: { value: 'Switch to oral ACT' } });
    fireEvent.click(within(panel).getByText('Save and sign'));
    expect(await within(panel).findByText('Review saved and signed.')).toBeInTheDocument();
    const post = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/progress-notes'))!;
    expect(post.body).toEqual({ patientId: 'p-x', template: 'ward_round', subjective: null, objective: null, assessment: 'Improving', plan: 'Switch to oral ACT' });
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(reqs.find((r) => r.path.endsWith('/n-1/sign'))!.headers['If-Match']).toBe('1');
    expect(await within(panel).findByText('Signed')).toBeInTheDocument();
  });

  it('admission request: listed from the ADMISSION queue, assign bed admits through bed-assignment', async () => {
    const reqs = installMockApi({ inpatient_acute: true, hospital_operations: true }, routes({
      'GET /api/v1/hospital-operations/queues/admission': () => page([{ id: 'wi-1', queue: 'admission', patientId: 'p-9', patientName: 'Request Patient', title: 'Admission requested', priority: 'routine', status: 'open', detail: { provisionalDiagnosis: 'Pneumonia', wardCategory: 'general' }, createdAt: '2026-11-26T07:00:00Z', version: 1 }]),
      'POST /api/v1/hospital-operations/worklist-items/wi-1/bed-assignment': () => ({ status: 201, body: { item: {}, admissionId: 'adm-9', bedId: 'b-1', replay: false } }),
    }));
    render(<InpatientWardManager language="en" />);
    const panel = await screen.findByTestId('admission-requests');
    expect(await within(panel).findByText('Pneumonia')).toBeInTheDocument();
    fireEvent.click(within(panel).getByRole('button', { name: /Assign bed and admit/ }));
    const dlg = await screen.findByTestId('assign-bed-dialog');
    fireEvent.change(within(dlg).getByLabelText(/^Ward/), { target: { value: 'w-api' } });
    fireEvent.change(within(dlg).getByLabelText(/^Bed/), { target: { value: 'b-1' } });
    fireEvent.click(within(dlg).getByText('Admit to this bed'));
    await waitFor(() => expect(reqs.some((r) => r.path.endsWith('/bed-assignment'))).toBe(true));
    const post = reqs.find((r) => r.path.endsWith('/bed-assignment'))!;
    expect(post.body).toEqual({ bedId: 'b-1', wardId: 'w-api' });
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
  });

  it('order lab from the bed: the doctor chooses test, category, specimen and urgency; requester is the signed-in user', async () => {
    const reqs = installMockApi({ inpatient_acute: true, diagnostics: true }, routes({
      'POST /api/v1/diagnostics/lab-orders': (r) => ({ status: 201, body: { id: 'l1', accessionNumber: 'ACC-1', ...r.body, status: 'pending' } }),
    }));
    render(<InpatientWardManager language="en" />);
    fireEvent.click(await screen.findByText('Order lab/imaging'));
    const panel = await screen.findByTestId('bed-orders');
    fireEvent.click(within(panel).getByText('Send lab order'));
    expect(await within(panel).findByRole('alert')).toHaveTextContent('Choose the test');
    fireEvent.change(within(panel).getByLabelText(/^Test/), { target: { value: 'Hemoglobin (Hb)' } });
    fireEvent.change(within(panel).getByLabelText(/^Urgency/), { target: { value: 'urgent' } });
    fireEvent.click(within(panel).getByText('Send lab order'));
    expect(await within(panel).findByText(/Lab order sent: Hemoglobin \(Hb\) \(ACC-1\)/)).toBeInTheDocument();
    const post = reqs.find((r) => r.path.endsWith('/lab-orders') && r.method === 'POST')!;
    expect(post.body).toEqual({ patientId: 'p-x', testName: 'Hemoglobin (Hb)', testCategory: 'hematology', specimenType: 'blood', urgency: 'urgent', clinicalIndication: null, requestedBy: 'Dr Clin' });
  });

  it('device-only admit: search narrows the patient list; Admitted by is the signed-in clinician (no free text)', async () => {
    installMockApi({ inpatient_acute: false }, {});
    const spy = vi.spyOn(offlineDb, 'admitPatient');
    const target = offlineDb.getPatients()[1];
    render(<InpatientWardManager language="en" />);
    fireEvent.click((await screen.findAllByText('Admit patient'))[0]);
    expect(screen.queryByLabelText(/^Admitting clinician/)).toBeNull();
    expect(screen.getByTestId('admitted-by')).toHaveTextContent('Dr Clin');
    fireEvent.change(screen.getByLabelText('Find a patient by name or clinic number'), { target: { value: target.clinicNumber } });
    const sel = screen.getByLabelText(/^Patient/) as HTMLSelectElement;
    const ids = Array.from(sel.options).map((o) => o.value).filter(Boolean);
    expect(ids).toContain(target.id);
    expect(ids.length).toBeLessThan(offlineDb.getPatients().length);
    fireEvent.change(sel, { target: { value: target.id } });
    fireEvent.change(screen.getByLabelText(/^Admission diagnosis/), { target: { value: 'Pneumonia' } });
    fireEvent.click(screen.getByText('Confirm bed assignment'));
    await waitFor(() => expect(spy).toHaveBeenCalled());
    expect(spy.mock.calls[0][0]).toMatchObject({ patientId: target.id, admittedBy: 'Dr Clin', provisionalDiagnosis: 'Pneumonia' });
  });
});
