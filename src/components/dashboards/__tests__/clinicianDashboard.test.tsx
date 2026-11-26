/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Doctor dashboard: one data source (tiles, gauge and widgets read the same stores), "Next patient" never an arbitrary patient, QR lookup
 * on the server registry in server mode, referrals open the Referrals screen (and the device never counts remote consults), prescription
 * rows carry patient names, lab widgets filter on the server, and critical results to acknowledge. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, waitFor, within, fireEvent } from '@testing-library/react';
import { configureApiRuntime } from '../../../api/apiRuntime';
import { offlineDb } from '../../../db/offlineSqlEngine';
import { ClinicianDashboard, nextClinicianPatient, type ClinicianQueueRow } from '../clinical';

const BASE = 'https://api.test';
const NOW = new Date().toISOString();
const preconsult = (id: string, name: string, acuity: string, vitals: boolean, createdAt = NOW) => ({
  preconsult: { id: `pc-${id}`, patientId: id, patientName: name, clinicNumber: `C-${id}`, triageAcuity: acuity, status: 'waiting', createdAt, reasonForVisit: 'x', symptoms: [] },
  latestVitals: vitals ? { acuity, recordedAt: createdAt } : null,
});
const labs = [
  { id: 'l-crit', patientId: 'p1', patientName: 'Synthetic Ada', testName: 'Potassium', specimenStatus: 'completed', status: 'completed', verifiedBy: null, requestedAt: NOW, hasCriticalResult: true, results: [] },
  { id: 'l-done', patientId: 'p2', patientName: 'Synthetic Ben', testName: 'FBC', specimenStatus: 'completed', status: 'completed', verifiedBy: null, requestedAt: NOW, hasCriticalResult: false, results: [] },
];

interface Req { path: string; method: string }
function install(flags: string[], over: Record<string, unknown> = {}) {
  const reqs: Req[] = [];
  const fetchImpl = (async (url: string, init?: RequestInit) => {
    const path = url.replace(BASE, '');
    reqs.push({ path, method: init?.method ?? 'GET' });
    const reply = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body, headers: new Headers({ 'content-type': 'application/json' }) }) as unknown as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply(200, { flags: Object.fromEntries(flags.map((m) => [m, true])) });
    const p = path.split('?')[0];
    for (const [k, v] of Object.entries(over)) if (p.endsWith(k)) return reply(200, v);
    if (p.endsWith('/preconsults')) return reply(200, { items: [preconsult('p9', 'Synthetic Routine', 'routine', true), preconsult('p1', 'Synthetic Ada', 'emergency', true), preconsult('p3', 'Synthetic Waiting', 'urgent', false)], nextCursor: null });
    if (p.endsWith('/lab-orders')) return reply(200, { items: labs, nextCursor: null });
    if (p.endsWith('/lab-results/l-crit/loop')) return reply(200, { labOrderId: 'l-crit', orderVersion: 2, status: 'completed', critical: true, orderingClinician: 'dr.synthetic', activeCovers: [], acknowledgements: [], acknowledged: false, canAcknowledge: true, communications: [], communicated: false, escalation: { status: 'pending' }, routings: [] });
    if (p.endsWith('/beds')) return reply(200, { items: [{ id: 'b1', status: 'occupied' }, { id: 'b2', status: 'available' }], nextCursor: null });
    if (p.endsWith('/prescription-orders')) return reply(200, { items: [{ id: 'rx1', patientId: 'p2', state: 'ordered', lines: [{ medicationName: 'Synthetic amoxicillin' }] }], nextCursor: null });
    if (p.endsWith('/referrals')) return reply(200, [{ id: 'r1', patientId: 'p2', priority: 'urgent', workflowStatus: 'requested', reason: 'Synthetic reason', recipientName: 'Synthetic cardiology', version: 1 }]);
    if (p.endsWith('/admissions')) return reply(200, { items: [], nextCursor: null });
    if (p === '/api/v1/patient-access/patients/p2') return reply(200, { id: 'p2', fullName: 'Synthetic Ben', clinicNumber: 'C-p2', age: 30, gender: 'male', phone: '', village: '' });
    if (p.endsWith('/patient-access/patients')) {
      const q = new URL(url).searchParams.get('q');
      return reply(200, { items: q === 'C-p7' ? [{ id: 'p7', fullName: 'Synthetic Server Only', clinicNumber: 'C-p7', age: 40, gender: 'female', phone: '', village: '' }] : [], nextCursor: null });
    }
    return reply(200, { items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
  return reqs;
}

const SERVER = ['outpatient_clinical', 'diagnostics', 'orders_medication', 'referrals', 'inpatient_acute', 'patient_access', 'mobile_practitioner'];
beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => configureApiRuntime(null));

describe('nextClinicianPatient', () => {
  const row = (id: string, acuity: ClinicianQueueRow['acuity'], triaged: boolean, createdAt: string): ClinicianQueueRow => ({ patientId: id, patientName: id, clinicNumber: id, acuity, triaged, createdAt });
  it('most acute triaged patient first, then the longest wait; null when nobody is triaged', () => {
    expect(nextClinicianPatient([row('a', 'routine', true, '2026-01-01T08:00:00Z'), row('b', 'urgent', true, '2026-01-01T09:00:00Z'), row('c', 'emergency', false, '2026-01-01T07:00:00Z')])?.patientId).toBe('b');
    expect(nextClinicianPatient([row('a', 'routine', true, '2026-01-01T09:00:00Z'), row('b', 'routine', true, '2026-01-01T08:00:00Z')])?.patientId).toBe('b');
    expect(nextClinicianPatient([row('c', 'emergency', false, '2026-01-01T07:00:00Z')])).toBeNull();
    expect(nextClinicianPatient([])).toBeNull();
  });
});

describe('ClinicianDashboard, server mode', () => {
  it('tiles read the server queue, beds and completed results (one source); lab reads ask the server for completed results', async () => {
    const reqs = install(SERVER);
    render(<ClinicianDashboard language="en" onQuickView={vi.fn()} onNavigate={vi.fn()} />);
    // Before the flags answer the device copy may show for an instant (as on every dashboard); wait for the server figures.
    await waitFor(() => expect(screen.getByTestId('kpi-clinician-encounters')).toHaveTextContent('1 emergency · 0 urgent'));
    expect(screen.getByTestId('kpi-clinician-encounters')).toHaveTextContent(/Ready for consultation\s*2/);
    expect(screen.getByTestId('kpi-clinician-triage')).toHaveTextContent(/Waiting for triage\s*1/);
    await waitFor(() => expect(screen.getByTestId('kpi-clinician-beds')).toHaveTextContent('50%'));
    await waitFor(() => expect(screen.getByTestId('kpi-clinician-critical-labs')).toHaveTextContent(/Critical lab results\s*1/));
    const labReads = reqs.filter((r) => r.path.startsWith('/api/v1/diagnostics/lab-orders'));
    expect(labReads.length).toBeGreaterThan(0);
    expect(labReads.every((r) => r.path.includes('status=completed'))).toBe(true);
  });

  it('"Next patient" is the most acute triaged patient from the server queue', async () => {
    install(SERVER);
    const qv = vi.fn();
    render(<ClinicianDashboard language="en" onQuickView={qv} onNavigate={vi.fn()} />);
    fireEvent.click(await screen.findByRole('button', { name: /Next patient: Synthetic Ada/ }));
    expect(qv).toHaveBeenCalledWith(expect.objectContaining({ kind: 'patient', id: 'p1', title: 'Synthetic Ada', targetTab: 'consult' }));
  });

  it('no triaged patient: no "Next patient" action at all (never the first patient on the device)', async () => {
    install(SERVER, { '/preconsults': { items: [preconsult('p3', 'Synthetic Waiting', 'urgent', false)], nextCursor: null } });
    render(<ClinicianDashboard language="en" onQuickView={vi.fn()} onNavigate={vi.fn()} />);
    await within(await screen.findByTestId('w-queue')).findByText('Server data');
    await waitFor(() => expect(screen.getByTestId('kpi-clinician-encounters')).toHaveTextContent(/Ready for consultation\s*0/));
    expect(screen.queryByRole('button', { name: /Next patient/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Patient Health Summary/ })).not.toBeInTheDocument();
  });

  it('QR lookup searches the server registry, not the device copy', async () => {
    const reqs = install(SERVER);
    const qv = vi.fn();
    render(<ClinicianDashboard language="en" onQuickView={qv} onNavigate={vi.fn()} />);
    fireEvent.click(screen.getByTestId('clinician-scan-qr-fab'));
    const dlg = await screen.findByTestId('clinician-qr-dialog');
    fireEvent.change(within(dlg).getByLabelText('QR code, clinic number or name'), { target: { value: 'C-p7' } });
    fireEvent.click(within(dlg).getByRole('button', { name: 'Open Patient' }));
    await waitFor(() => expect(qv).toHaveBeenCalledWith(expect.objectContaining({ id: 'p7', title: 'Synthetic Server Only' })));
    expect(reqs.some((r) => r.path.startsWith('/api/v1/patient-access/patients?') && r.path.includes('q=C-p7'))).toBe(true);
  });

  it('QR lookup: a device-only patient is not found in server mode', async () => {
    install(SERVER);
    const device = offlineDb.getPatients()[0];
    render(<ClinicianDashboard language="en" onQuickView={vi.fn()} onNavigate={vi.fn()} />);
    fireEvent.click(screen.getByTestId('clinician-scan-qr-fab'));
    const dlg = await screen.findByTestId('clinician-qr-dialog');
    fireEvent.change(within(dlg).getByLabelText('QR code, clinic number or name'), { target: { value: device.clinicNumber } });
    fireEvent.click(within(dlg).getByRole('button', { name: 'Open Patient' }));
    expect(await within(dlg).findByRole('alert')).toHaveTextContent('No patient matched');
  });

  it('referrals open the Referrals screen and name the patient; prescriptions show names, not ids', async () => {
    install(SERVER);
    const tabs: string[] = [];
    render(<ClinicianDashboard language="en" onQuickView={vi.fn()} onNavigate={(t) => tabs.push(t)} />);
    const ref = await screen.findByTestId('w-referrals');
    expect(await within(ref).findByText(/Synthetic Ben · Synthetic cardiology/)).toBeInTheDocument();
    fireEvent.click(within(ref).getByText('Open'));
    expect(tabs).toEqual(['scheduling-desk']);
    const rx = screen.getByTestId('w-orders');
    expect(await within(rx).findByText('Synthetic Ben')).toBeInTheDocument();
    expect(within(rx).queryByText('p2')).not.toBeInTheDocument();
  });

  it('critical results to acknowledge: from the result loop, with who may acknowledge', async () => {
    install(SERVER);
    render(<ClinicianDashboard language="en" onQuickView={vi.fn()} onNavigate={vi.fn()} />);
    const w = await screen.findByTestId('w-critical-ack');
    expect(await within(w).findByText('Synthetic Ada · Potassium')).toBeInTheDocument();
    expect(within(w).getByText('You can acknowledge')).toBeInTheDocument();
    expect(within(w).getByTestId('widget-value')).toHaveTextContent('1');
  });
});

describe('ClinicianDashboard, device mode', () => {
  it('no requests; referrals do not count remote consults; acknowledgement needs the server', async () => {
    const reqs = install([]);
    render(<ClinicianDashboard language="fr" onQuickView={vi.fn()} onNavigate={vi.fn()} />);
    const ref = await screen.findByTestId('w-referrals');
    await waitFor(() => expect(within(ref).getByTestId('widget-value')).toHaveTextContent('—'));
    expect(within(ref).getByText(/Les références sont conservées sur le serveur/)).toBeInTheDocument();
    const ack = screen.getByTestId('w-critical-ack');
    expect(within(ack).getByText('Disponible une fois connecté au serveur.')).toBeInTheDocument();
    expect(reqs.filter((r) => !r.path.startsWith('/api/v1/platform/api-flags'))).toHaveLength(0);
    const ready = offlineDb.getPreconsultQueue().filter((q) => q.vitals != null).length;
    expect(screen.getByTestId('kpi-clinician-encounters')).toHaveTextContent(new RegExp(`Prêts pour la consultation\\s*${ready}`));
  });
});
