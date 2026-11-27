/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Doctor consultation fixes: no demo values saved, required complaint / findings, allergy block with override (device and server check),
 * server decision-support route, no device fallback for the patient list in server mode, deferred onDataMutated, next patient,
 * admission and imaging actions, and the slip letterhead.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';

vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: 'Synthetic Clinician', clinicianRole: 'doctor', minSanteId: 'LIC-SYN-1', facilityName: 'Session Facility' } }) }));

import { DoctorConsultation } from '../DoctorConsultation.tsx';
import { EncounterSlipModal } from '../EncounterSlipModal.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { configureApiRuntime } from '../../api/apiRuntime';
import { translations } from '../../i18n/translations.ts';

const t = translations.en;
const esc = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const BASE = 'https://api.test';
interface Req { path: string; method: string; headers: Record<string, string>; body?: any }
function installApi(flagsOn: string[], handler: (r: Req) => { status: number; body: unknown } | undefined) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    const r: Req = { path: url.replace(BASE, ''), method: init.method ?? 'GET', headers: (init.headers ?? {}) as Record<string, string>, body: init.body ? JSON.parse(init.body as string) : undefined };
    reqs.push(r);
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response;
    if (r.path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flagsOn.map((m) => [m, true])) });
    const h = handler(r);
    return h ? reply(h.status, h.body) : reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}
const flagsLoaded = async (reqs: Req[]) => { await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/platform'))).toBe(true)); await new Promise((r) => setTimeout(r, 20)); };
const props = (id: string, extra: Partial<React.ComponentProps<typeof DoctorConsultation>> = {}) => ({
  language: 'en' as const, selectedPatientId: id, onSelectPatient: vi.fn(), onOpenEncounterSlip: vi.fn(), onDataMutated: vi.fn(), ...extra,
});
const fillNote = (complaint = 'Fever for two days') => {
  fireEvent.change(screen.getByPlaceholderText('Reason for this visit, in the patient’s words'), { target: { value: complaint } });
  fireEvent.change(screen.getByPlaceholderText(t.examNotesPlaceholder), { target: { value: 'Febrile, chest clear.' } });
  fireEvent.change(screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)'), { target: { value: 'B54 — Unspecified malaria' } });
};
const addRx = (medId: string) => {
  fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.selectMedication)}`)), { target: { value: medId } });
  fireEvent.change(screen.getByPlaceholderText('e.g. 500 mg or 1 tablet'), { target: { value: '500 mg' } });
  fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.frequency)}`)), { target: { value: t.freqTDS } });
  fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.rxDurationDays || t.durationDays)}`)), { target: { value: '5' } });
  fireEvent.change(screen.getByLabelText(new RegExp(`^${esc(t.quantity)}`)), { target: { value: '15' } });
  fireEvent.click(screen.getByRole('button', { name: new RegExp(t.addPrescription, 'i') }));
};
const save = () => fireEvent.click(screen.getByRole('button', { name: new RegExp(esc(t.completeEncounter), 'i') }));

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); Element.prototype.scrollIntoView = vi.fn(); });
afterEach(() => { configureApiRuntime(null); vi.restoreAllMocks(); });

describe('DoctorConsultation: no demo values', () => {
  it('starts with follow-up off, empty prescription fields, and refuses to save without complaint and findings', async () => {
    const p = offlineDb.getPatients().find((x) => x.id === 'p-101')!;
    const spy = vi.spyOn(offlineDb, 'createEncounter');
    const pr = props(p.id);
    render(<DoctorConsultation {...pr} />);
    expect((screen.getByRole('checkbox', { name: /Follow-up required/ }) as HTMLInputElement).checked).toBe(false);
    expect((screen.getByPlaceholderText('e.g. 500 mg or 1 tablet') as HTMLInputElement).value).toBe('');
    expect((screen.getByLabelText(new RegExp(`^${esc(t.selectMedication)}`)) as HTMLSelectElement).value).toBe('');
    fireEvent.change(screen.getByPlaceholderText('Reason for this visit, in the patient’s words'), { target: { value: '' } });
    fireEvent.change(screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)'), { target: { value: 'Dx' } });
    save();
    expect(await screen.findByText(/Required before signing:/)).toHaveTextContent(/Chief complaint.*Examination findings/);
    expect(spy).not.toHaveBeenCalled();
    expect(pr.onDataMutated).not.toHaveBeenCalled();
  });

  it('prefills the chief complaint from the triage reason for visit and shows chronic conditions, allergies and past visits', () => {
    const q = offlineDb.getPreconsultQueue().find((x) => x.patientId === 'p-101')!;
    render(<DoctorConsultation {...props('p-101')} />);
    expect((screen.getByPlaceholderText('Reason for this visit, in the patient’s words') as HTMLInputElement).value).toBe(q.reasonForVisit);
    expect(screen.getByTestId('consult-chronic')).toHaveTextContent('Hypertension');
    expect(screen.getByTestId('consult-allergies')).toHaveTextContent('Penicillin');
    expect(screen.getByTestId('consult-past-visits')).toBeInTheDocument();
  });

  it('a lab order needs a typed indication and is reported to the app only when the consultation is saved', async () => {
    const pr = props('p-101');
    const lab = vi.spyOn(offlineDb, 'createLabOrder');
    render(<DoctorConsultation {...pr} />);
    fireEvent.click(screen.getByText('Send to laboratory'));
    expect((await screen.findAllByText('Enter the clinical indication for the laboratory.')).length).toBeGreaterThan(0);
    expect(lab).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/^Urgency/), { target: { value: 'stat_emergency' } });
    fireEvent.change(screen.getByLabelText(/^Indication/), { target: { value: 'Fever, rule out malaria' } });
    fireEvent.click(screen.getByText('Send to laboratory'));
    expect(lab).toHaveBeenCalledWith(expect.objectContaining({ clinicalIndication: 'Fever, rule out malaria', urgency: 'stat_emergency' }));
    expect(pr.onDataMutated).not.toHaveBeenCalled();
    fillNote();
    save();
    await waitFor(() => expect(pr.onDataMutated).toHaveBeenCalledTimes(1));
  });
});

describe('DoctorConsultation: medication safety', () => {
  it('device mode: an allergy conflict blocks signing until an override reason is recorded', async () => {
    const pr = props('p-101');
    const spy = vi.spyOn(offlineDb, 'createEncounter');
    render(<DoctorConsultation {...pr} />);
    addRx('inv-2'); // Amoxicillin vs recorded Penicillin allergy
    expect(screen.getByTestId('consult-allergy-conflicts')).toHaveTextContent(/Amoxicillin 500mg.*Penicillin/);
    fillNote();
    save();
    expect((await screen.findAllByText(/An allergy conflict blocks signing/)).length).toBeGreaterThan(0);
    expect(spy).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/^Allergy override reason/), { target: { value: 'Tolerated amoxicillin last year' } });
    save();
    await waitFor(() => expect(spy).toHaveBeenCalledTimes(1));
    expect(spy.mock.calls[0][0].encounterNotes).toMatch(/^Allergy override: Tolerated amoxicillin last year/);
    expect(spy.mock.calls[0][0].prescriptions[0]).toMatchObject({ dosage: '500 mg', durationDays: 5, quantityDispensed: 15 });
  });

  it('server mode: runs the server check with ATC codes and blocks on an allergy finding', async () => {
    const enc = { id: 'enc-1', patientId: 'p-101', patientName: 'P', clinicNumber: 'x', date: '2026-11-26', clinicianName: 'Synthetic Clinician', clinicianRole: 'doctor', chiefComplaint: 'c', examinationNotes: 'n', primaryDiagnosis: 'Dx', labTests: [], prescriptions: [], followUpRequired: false };
    const reqs = installApi(['outpatient_clinical', 'orders_medication', 'diagnostics'], (r) => {
      if (r.method === 'GET' && r.path.startsWith('/api/v1/orders-medication/stock-lots')) return { status: 200, body: { items: [{ id: 'lot-amox', name: 'Amoxicillin 500mg', category: 'antibiotic', form: 'tablet', unit: 'caps', stockQuantity: 50, batchNumber: 'B1' }], nextCursor: null } };
      if (r.method === 'POST' && r.path === '/api/v1/orders-medication/medication-safety/checks') return { status: 200, body: { dataset: { source: 'Clinic', sourceVersion: '1', version: 1 }, findings: [{ type: 'allergy', severity: 'contraindicated', message: 'Proposed drug ATC:J01CA04 matches the recorded allergy ATC:J01C.', codes: [] }, { type: 'interaction', severity: 'moderate', message: 'Synthetic interaction', codes: [] }], notChecked: [], review: 'Clinician review required' } };
      if (r.method === 'POST' && r.path.endsWith('/encounters')) return { status: 201, body: { encounter: enc, followUp: null, closedVisits: 0 } };
      if (r.method === 'POST' && r.path.endsWith('/prescription-orders')) return { status: 201, body: { id: 'po1' } };
      return undefined;
    });
    const pr = props('p-101');
    render(<DoctorConsultation {...pr} />);
    await flagsLoaded(reqs);
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith('/api/v1/orders-medication/stock-lots'))).toBe(true));
    await new Promise((r) => setTimeout(r, 20));
    addRx('lot-amox');
    fillNote('Cough');
    fireEvent.change(screen.getByLabelText('Signature reference'), { target: { value: 'sig-1' } });
    save();
    expect(await screen.findByTestId('consult-server-safety')).toHaveTextContent(/Synthetic interaction/);
    const check = reqs.find((r) => r.method === 'POST' && r.path === '/api/v1/orders-medication/medication-safety/checks')!;
    expect(check.body.proposed).toEqual([{ drug: { system: 'ATC', code: 'J01CA04' } }]);
    expect(check.body.allergies).toEqual([{ system: 'ATC', code: 'J01C' }]);
    expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/encounters'))).toBe(false);
    fireEvent.change(screen.getByLabelText(/^Allergy override reason/), { target: { value: 'Desensitised' } });
    save();
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path.endsWith('/prescription-orders'))).toBe(true));
    const encPost = reqs.find((r) => r.method === 'POST' && r.path.endsWith('/encounters'))!;
    expect(encPost.body.encounterNotes).toMatch(/Allergy override: Desensitised/);
    expect(encPost.body.chiefComplaint).toBe('Cough');
    expect(encPost.body.followUpRequired).toBe(false);
    // onDataMutated only after the encounter AND the prescription order resolved
    await waitFor(() => expect(pr.onDataMutated).toHaveBeenCalledTimes(1));
  });
});

describe('DoctorConsultation: server mode reads', () => {
  it('decision-support alerts come from the server route, not the device rules', async () => {
    const preconsult = { id: 'pc-1', patientId: 'p-101', patientName: 'Maria Elena Santos', clinicNumber: 'x', reasonForVisit: 'Fever', symptoms: ['Fever'], durationValue: 2, durationUnit: 'days', painScore: 2, triageAcuity: 'urgent', createdAt: '2026-11-26T08:00:00Z' };
    const reqs = installApi(['outpatient_clinical'], (r) => {
      if (r.method === 'GET' && r.path.startsWith('/api/v1/outpatient-clinical/preconsults')) return { status: 200, body: { items: [{ preconsult, latestVitals: { vitals: { heartRate: 124, temperatureC: 39.4, respiratoryRate: 26, spO2Percent: 93, systolicBp: 98 } } }], nextCursor: null } };
      if (r.method === 'POST' && r.path === '/api/v1/outpatient-clinical/decision-support/alerts') return { status: 200, body: { alerts: [{ type: 'sepsis', severity: 'critical', title: 'Server sepsis alert', message: 'm', recommendation: 'r', triggeredBy: [], notice: 'n' }], policyVersion: 0, policyLabel: 'x' } };
      return undefined;
    });
    const local = vi.spyOn(offlineDb, 'evaluateCdsRules');
    render(<DoctorConsultation {...props('p-101')} />);
    await flagsLoaded(reqs);
    local.mockClear(); // before the tenant flags load the screen is in device mode
    expect(await screen.findByText('Server sepsis alert')).toBeInTheDocument();
    const post = reqs.find((r) => r.path === '/api/v1/outpatient-clinical/decision-support/alerts')!;
    expect(post.body).toMatchObject({ age: 34, vitals: { heartRate: 124, respiratoryRate: 26 } });
    expect(local).not.toHaveBeenCalled();
    expect(screen.getByTestId('consult-news2')).toHaveTextContent(/NEWS2 \(partial\)/);
    expect(reqs.some((r) => r.method === 'GET' && r.path.startsWith('/api/v1/outpatient-clinical/encounters?') && r.path.includes('patientId=p-101'))).toBe(true);
  });

  it('a failed patient-list read shows an error with retry and never the device patients', async () => {
    const reqs = installApi(['patient_access'], (r) => (r.method === 'GET' && r.path.startsWith('/api/v1/patient-access/patients') ? { status: 503, body: { title: 'ERR', status: 503, detail: 'down' } } : undefined));
    render(<DoctorConsultation {...props('')} />);
    expect(await screen.findByTestId('consult-patients-error')).toHaveTextContent(/Could not load the patient list from the server/);
    fireEvent.click(screen.getAllByText('All patients')[0]);
    expect(screen.queryByText('Maria Elena Santos')).toBeNull();
    const before = reqs.filter((r) => r.path.startsWith('/api/v1/patient-access/patients')).length;
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    await waitFor(() => expect(reqs.filter((r) => r.path.startsWith('/api/v1/patient-access/patients')).length).toBeGreaterThan(before));
  });
});

describe('DoctorConsultation: after saving and other actions', () => {
  it('offers the next waiting patient and clears the form', async () => {
    const next = offlineDb.getPreconsultQueue().find((q) => q.patientId !== 'p-101')!;
    const pr = props('p-101');
    render(<DoctorConsultation {...pr} />);
    fillNote();
    save();
    const btn = await screen.findByTestId('consult-next-patient');
    expect(btn).toHaveTextContent(next.patientName);
    expect((screen.getByPlaceholderText(t.examNotesPlaceholder) as HTMLTextAreaElement).value).toBe('');
    fireEvent.click(btn);
    expect(pr.onSelectPatient).toHaveBeenCalledWith(next.patientId);
  });

  it('request admission calls back with the patient; imaging orders go to the device store in device mode', () => {
    const onRequestAdmission = vi.fn();
    const rad = vi.spyOn(offlineDb, 'orderRadiology');
    render(<DoctorConsultation {...props('p-101', { onRequestAdmission })} />);
    fireEvent.click(screen.getByTestId('consult-request-admission'));
    expect(onRequestAdmission).toHaveBeenCalledWith('p-101');
    fireEvent.change(screen.getByLabelText(/^Study type/), { target: { value: 'ultrasound' } });
    fireEvent.change(screen.getByLabelText(/^Body part/), { target: { value: 'Abdomen' } });
    fireEvent.click(screen.getByRole('button', { name: /Order imaging/ }));
    expect(rad).toHaveBeenCalledWith({ patientId: 'p-101', type: 'ultrasound', bodyPart: 'Abdomen' });
  });

  it('French labels', () => {
    render(<DoctorConsultation {...props('p-101')} language="fr" />);
    expect(screen.getByText('Visites précédentes')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Demander l'imagerie/ })).toBeInTheDocument();
  });
});

describe('EncounterSlipModal letterhead', () => {
  const enc = { id: 'e1', patientId: 'p-101', patientName: 'Synthetic Patient', clinicNumber: 'MC-1', date: '2026-11-26', clinicianName: 'Synthetic Clinician', clinicianRole: 'doctor', chiefComplaint: 'Fever', examinationNotes: 'n', primaryDiagnosis: 'B54 — Unspecified malaria', vitals: {}, labTests: [], prescriptions: [], followUpRequired: false } as never;
  it('device mode shows this device\'s facility, never the van unit, and Escape closes', () => {
    const onClose = vi.fn();
    render(<EncounterSlipModal encounter={enc} language="en" onClose={onClose} />);
    expect(screen.getByTestId('slip-facility')).toHaveTextContent(offlineDb.getFacilityAccount().facilityName);
    expect(screen.queryByText(/Mobile Medical Van Unit/)).toBeNull();
    expect(screen.getByText('No medicine prescribed.')).toBeInTheDocument();
    fireEvent.keyDown(window, { key: 'Escape' });
    expect(onClose).toHaveBeenCalled();
  });
  it('server mode uses the session facility when no letterhead is configured', async () => {
    installApi([], () => undefined);
    render(<EncounterSlipModal encounter={enc} language="fr" onClose={vi.fn()} />);
    expect(screen.getByTestId('slip-facility')).toHaveTextContent('Session Facility');
    expect(screen.getByText('Fiche de consultation et de sortie')).toBeInTheDocument();
  });
});
