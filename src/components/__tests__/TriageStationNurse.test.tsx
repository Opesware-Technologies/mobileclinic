/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * TriageStation for the nurse (triage_nurse): nursing save route, Re-triage instead of Consult, NEWS2 inputs and server NEWS2,
 * server walk-in registration, visible patient-list load error, preselected patient, signed-in recorder, no invented demographics.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { TriageStation } from '../TriageStation.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { translations } from '../../i18n/translations.ts';
import { configureApiRuntime } from '../../api/apiRuntime';

const t = translations.en;
const BASE = 'https://api.test';
const OP = '/api/v1/outpatient-clinical';
const PA = '/api/v1/patient-access';

const preconsult = {
  id: 'pc-srv-1', patientId: 'srv-p1', patientName: 'Server Queue Patient', clinicNumber: 'MC-0900', reasonForVisit: 'Server fever',
  symptoms: ['Fièvre / Frissons'], durationValue: 3, durationUnit: 'days', tookPriorMedication: false, painScore: 4,
  triageAcuity: 'urgent', status: 'waiting', createdAt: '2026-11-01T10:00:00Z',
};
const srvPatient = {
  id: 'srv-p1', clinicNumber: 'MC-0900', fullName: 'Server Queue Patient', age: 40, gender: 'female', phone: '', village: 'Akwa',
  knownAllergies: [], chronicConditions: [], registeredAt: '2026-11-01T09:00:00Z',
};
const news2 = {
  status: 'computed', score: 6, riskLevel: 'medium', triggerCode: 'MEDIUM', redParameters: [], responsibleClinicianNotified: false, notice: 'n',
};

interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(opts: { flags: Record<string, boolean>; patientsStatus?: number }) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: opts.flags });
    if (r.method === 'GET' && r.path.startsWith(`${OP}/preconsults`)) return reply(200, { items: [{ preconsult }], nextCursor: null });
    if (r.method === 'GET' && r.path.startsWith(`${PA}/patients`)) {
      if (opts.patientsStatus && opts.patientsStatus >= 400) return reply(opts.patientsStatus, { title: 'Forbidden', status: opts.patientsStatus, detail: 'role refused' });
      return reply(200, { items: [srvPatient], nextCursor: null });
    }
    if (r.method === 'POST' && r.path === `${PA}/patients`) return reply(201, { ...srvPatient, ...r.body, id: 'srv-new', clinicNumber: 'MC-0901', registeredAt: '2026-11-26T10:00:00Z' });
    if (r.method === 'POST' && (r.path === `${OP}/nursing/preconsults` || r.path === `${OP}/preconsults`)) {
      return reply(201, { preconsult, score: { score: 5, acuity: 'urgent', label: 'Urgent', triggers: [], rationale: '', recommendedAction: '' }, alerts: [], news2 });
    }
    return reply(404, {});
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const posts = (reqs: Req[]) => reqs.filter((r) => r.method === 'POST');

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

const renderNurse = (extra: Partial<React.ComponentProps<typeof TriageStation>> = {}) => {
  const onConsult = vi.fn();
  render(<TriageStation language="en" roles={['triage_nurse']} onSelectPatientForConsult={onConsult} onDataMutated={vi.fn()} {...extra} />);
  return onConsult;
};

describe('TriageStation as a nurse', () => {
  it('server mode: Re-triage (no Consult) loads the queued patient; save goes to /nursing/preconsults with ACVPU + oxygen; server NEWS2 shown', async () => {
    const reqs = installApi({ flags: { outpatient_clinical: true } });
    const onConsult = renderNurse();
    const retriage = await screen.findByRole('button', { name: 'Re-triage: Server Queue Patient' });
    expect(screen.queryByRole('button', { name: /^Consult$/ })).not.toBeInTheDocument();
    fireEvent.click(retriage);
    // Previous answers are loaded; the stored French symptom maps to the stable English value.
    expect(await screen.findByDisplayValue('Server fever')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: t.symptomFever })).toHaveAttribute('aria-pressed', 'true');
    fireEvent.click(screen.getByRole('button', { name: /^A · Alert$/ }));
    fireEvent.click(screen.getByRole('button', { name: 'Supplemental oxygen' }));
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') }));
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    const post = posts(reqs)[0];
    expect(post.path).toBe(`${OP}/nursing/preconsults`);
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ patientId: 'srv-p1', reasonForVisit: 'Server fever', durationValue: 3, symptoms: [t.symptomFever], observations: { consciousness: 'A', onSupplementalO2: true } });
    expect(post.body.acuity).toBeUndefined();
    const status = await screen.findByText(/Where the patient went/);
    const box = status.closest('[role="status"]') as HTMLElement;
    expect(box).toHaveTextContent(/Server Queue Patient is now waiting for the doctor/);
    expect(within(box).getByTestId('triage-saved-news2')).toHaveTextContent(/NEWS2 6 · Risk: Medium \(computed by the server\)/);
    expect(onConsult).not.toHaveBeenCalled();
  });

  it('a clinician keeps Consult and the clinician route', async () => {
    const reqs = installApi({ flags: { outpatient_clinical: true } });
    const onConsult = renderNurse({ roles: ['clinician'] });
    fireEvent.click(await screen.findByRole('button', { name: 'Consult' }));
    expect(onConsult).toHaveBeenCalledWith('srv-p1');
    fireEvent.click(screen.getAllByRole('button', { name: /Select →/i })[0]);
    fireEvent.change(screen.getByPlaceholderText(t.qReasonPlaceholder), { target: { value: 'Cough' } });
    fireEvent.change(screen.getByLabelText(t.qDuration), { target: { value: '1' } });
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') }));
    await waitFor(() => expect(posts(reqs)).toHaveLength(1));
    expect(posts(reqs)[0].path).toBe(`${OP}/preconsults`);
    expect(posts(reqs)[0].body.observations).toBeUndefined();
  });

  it('server mode: walk-in registration posts to /patient-access/patients and opens the new patient', async () => {
    const reqs = installApi({ flags: { outpatient_clinical: true, patient_access: true } });
    const create = vi.spyOn(offlineDb, 'createPatient');
    renderNurse();
    await screen.findAllByText('Server Queue Patient');
    fireEvent.click(screen.getAllByText(t.newPatientIntake)[0]);
    fireEvent.change(screen.getByLabelText(/Full name/), { target: { value: 'Alice Bih' } });
    fireEvent.change(screen.getByLabelText(/Age \(years\)/), { target: { value: '34' } });
    fireEvent.change(screen.getByLabelText(/Village \/ community/), { target: { value: 'Molyko' } });
    fireEvent.click(screen.getByRole('button', { name: /Register & continue/i }));
    await waitFor(() => expect(posts(reqs).some((r) => r.path === `${PA}/patients`)).toBe(true));
    const reg = posts(reqs).find((r) => r.path === `${PA}/patients`)!;
    expect(reg.body).toMatchObject({ fullName: 'Alice Bih', age: 34, village: 'Molyko', phone: '', knownAllergies: [] });
    expect(reg.body.nationalHealthId ?? null).toBeNull();
    expect(reg.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(await screen.findByRole('heading', { name: 'Alice Bih' })).toBeInTheDocument();
    expect(create).not.toHaveBeenCalled();
  });

  it('server mode: a patient-list load error is shown with Retry, the device list is not used instead', async () => {
    installApi({ flags: { outpatient_clinical: true, patient_access: true }, patientsStatus: 403 });
    renderNurse();
    expect(await screen.findByText(/Could not load the patient list from the server/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument();
    expect(screen.queryByText(offlineDb.getPatients()[0].fullName)).not.toBeInTheDocument();
  });

  it('initialPatientId preselects the patient; offline save records the signed-in-or-device user, not a fixed nurse', async () => {
    const p = offlineDb.getPatients()[1];
    const create = vi.spyOn(offlineDb, 'createPreconsult');
    renderNurse({ initialPatientId: p.id });
    expect(screen.getByRole('heading', { name: p.fullName })).toBeInTheDocument();
    fireEvent.change(screen.getByPlaceholderText(t.qReasonPlaceholder), { target: { value: 'Headache' } });
    fireEvent.change(screen.getByLabelText(t.qDuration), { target: { value: '2' } });
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') }));
    await waitFor(() => expect(create).toHaveBeenCalledTimes(1));
    expect(create.mock.calls[0][2]).not.toBe('Nurse Beatrice');
    expect(create.mock.calls[0][2]).toBe(offlineDb.getCurrentUser().fullName);
    expect(create.mock.calls[0][0].symptoms).toEqual([]);
    expect(await screen.findByRole('status')).toHaveTextContent(t.triageCompleted);
  });

  it('missing duration is refused (no invented 2 days); pain can be 0', async () => {
    const create = vi.spyOn(offlineDb, 'createPreconsult');
    renderNurse({ initialPatientId: offlineDb.getPatients()[0].id });
    const pain = screen.getByRole('slider');
    expect(pain).toHaveAttribute('min', '0');
    fireEvent.change(screen.getByPlaceholderText(t.qReasonPlaceholder), { target: { value: 'Rash' } });
    fireEvent.click(screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') }));
    expect(screen.getByLabelText(t.qDuration)).toHaveAttribute('aria-invalid', 'true');
    expect(create).not.toHaveBeenCalled();
  });

  it('shows NEWS2 live once all seven parameters are recorded', () => {
    renderNurse({ initialPatientId: offlineDb.getPatients()[0].id });
    expect(screen.getByTestId('news2-score')).toHaveTextContent('–');
    fireEvent.change(screen.getByPlaceholderText('18'), { target: { value: '22' } }); // RR 2
    fireEvent.change(screen.getByPlaceholderText('98'), { target: { value: '95' } }); // SpO2 1
    fireEvent.change(screen.getByPlaceholderText('36.8'), { target: { value: '38.5' } }); // T 1
    fireEvent.change(screen.getByPlaceholderText('120'), { target: { value: '120' } }); // SBP 0
    fireEvent.change(screen.getByPlaceholderText('72'), { target: { value: '95' } }); // HR 1
    fireEvent.click(screen.getByRole('button', { name: /^A · Alert$/ }));
    expect(screen.getByTestId('news2-panel')).toHaveTextContent(/Missing: Oxygen/);
    fireEvent.click(screen.getByRole('button', { name: 'Room air' }));
    expect(screen.getByTestId('news2-score')).toHaveTextContent('5');
    expect(screen.getByTestId('news2-panel')).toHaveTextContent(/Risk:\s*Medium/);
  });

  it('French screen: nurse labels are translated', async () => {
    installApi({ flags: { outpatient_clinical: true } });
    render(<TriageStation language="fr" roles={['triage_nurse']} onSelectPatientForConsult={vi.fn()} onDataMutated={vi.fn()} initialPatientId={offlineDb.getPatients()[0].id} />);
    expect(await screen.findByRole('button', { name: 'Re-trier: Server Queue Patient' })).toBeInTheDocument();
  });
});
