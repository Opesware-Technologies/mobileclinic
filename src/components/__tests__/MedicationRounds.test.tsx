/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medication rounds (web eMAR): patient names instead of ids, overdue highlighting, per-dose bedside dialog with the safety check,
 * the high-alert witness token (never secondCheckerId), allergy override, translated not-given reasons, witness PIN, and no ordering for nurses.
 * PRN: as-needed orders are listed per patient (never as due doses) with the last dose and the next allowed time; "Give now" uses the PRN routes.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, cleanup, within } from '@testing-library/react';
import { MedicationRounds } from '../MedicationRounds.tsx';
import { installApi, uninstallApi, apiCalls, type Req, type Reply } from './wiringTestKit';

afterEach(() => { cleanup(); uninstallApi(); vi.restoreAllMocks(); });

const now = Date.now();
const iso = (minFromNow: number) => new Date(now + minFromNow * 60000).toISOString();
const order = { id: 'o1', patientId: 'p1', drugCode: 'HEP', drugName: 'Heparin', doseValue: 5000, doseUnit: 'IU', route: 'sc' };
const order2 = { id: 'o2', patientId: 'p1', drugCode: 'AMOX', drugName: 'Amoxicillin', doseValue: 500, doseUnit: 'mg', route: 'oral' };
const due = { id: 't1', orderId: 'o1', patientId: 'p1', scheduledAt: iso(5), status: 'scheduled' };
const overdue = { id: 't2', orderId: 'o2', patientId: 'p1', scheduledAt: iso(-240), status: 'scheduled', withinWindow: false };
const given = { id: 't0', orderId: 'o2', patientId: 'p1', scheduledAt: iso(-600), status: 'refused', reasonCode: 'patient_refused', administeredAt: iso(-590) };
const admission = { id: 'a1', patientId: 'p1', patientName: 'Marie Ngono', wardId: 'w1', bedId: 'b1', admittedAt: iso(-3000), provisionalDiagnosis: 'Malaria', status: 'admitted', version: 1 };

function server(over: (r: Req) => Reply | undefined = () => undefined, safety: Record<string, unknown> = { highAlert: false, allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true }) {
  return (r: Req): Reply | undefined => {
    const o = over(r); if (o) return o;
    const p = r.path.split('?')[0];
    if (p.endsWith('/safety-check')) return { status: 200, body: { taskId: 't1', patientId: 'p1', ...safety } };
    if (p.endsWith('/emar/config')) return { status: 200, body: { version: 1, windowMinutes: 60, timeCriticalWindowMinutes: 30, configured: true } };
    if (p.endsWith('/emar/orders')) return { status: 200, body: [order, order2] };
    if (p.endsWith('/emar/administrations')) return { status: 200, body: r.path.includes('status=scheduled') ? [due, overdue] : [due, overdue, given] };
    if (p.endsWith('/inpatient-acute/wards')) return { status: 200, body: { items: [{ id: 'w1', name: 'Medical ward', category: 'general', capacity: 4 }] } };
    if (p.endsWith('/inpatient-acute/beds')) return { status: 200, body: { items: [{ id: 'b1', wardId: 'w1', label: 'M-04', status: 'occupied', currentAdmissionId: 'a1' }] } };
    if (p.endsWith('/inpatient-acute/admissions')) return { status: 200, body: { items: [admission] } };
    return undefined;
  };
}

async function openDose(id: string) {
  const row = await screen.findByTestId(`dose-${id}`, {}, { timeout: 3000 });
  fireEvent.click(within(row).getByText('Give or record'));
}

describe('MedicationRounds', () => {
  it('lists doses with the patient name, ward and bed; overdue doses are separate and highlighted; nurses get no order form', async () => {
    installApi(['emar', 'inpatient_acute'], server());
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    expect(await screen.findByText('Heparin')).toBeInTheDocument();
    const row = await screen.findByTestId('dose-t1');
    await waitFor(() => expect(within(row).getByText('Marie Ngono')).toBeInTheDocument());
    expect(within(row).getByText('Medical ward · Bed M-04')).toBeInTheDocument();
    expect(screen.queryByText('p1')).toBeNull();
    expect(screen.queryByTestId('emar-order-form')).toBeNull();
    fireEvent.click(screen.getByRole('tab', { name: /Overdue/ }));
    expect(screen.getByTestId('dose-t2').className).toMatch(/bg-red/);
    expect(within(screen.getByTestId('dose-t2')).getByText('Overdue')).toBeInTheDocument();
  });

  it('history for the preselected patient shows translated not-given reasons', async () => {
    installApi(['emar'], server());
    render(<MedicationRounds language="fr" roles={['triage_nurse']} patientId="p1" />);
    await screen.findByText('Heparin');
    fireEvent.click(screen.getByRole('tab', { name: /Données \/ non données/ }));
    expect(await screen.findByText('Refus du patient')).toBeInTheDocument();
    expect(screen.queryByText('patient_refused')).toBeNull();
  });

  it('high-alert dose: safety check first, witness token from a second checker, then administer with witnessToken (no secondCheckerId)', async () => {
    const reqs = installApi(['emar'], server((r) => {
      if (r.path.endsWith('/witness')) return { status: 201, body: { witnessToken: 'wt-123', witnessUserId: 'nurse-2', expiresAt: iso(10) } };
      if (r.path.endsWith('/administer')) return { status: 201, body: { ...due, status: 'given' } };
      return undefined;
    }, { highAlert: true, highAlertLabel: 'Anticoagulant', allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true }));
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    await openDose('t1');
    const dlg = await screen.findByTestId('dose-dialog');
    expect(await within(dlg).findByText(/High-alert medicine/)).toBeInTheDocument();
    expect(apiCalls(reqs).some((r) => r.path.endsWith('/t1/safety-check'))).toBe(true);
    const give = within(dlg).getByRole('button', { name: 'Record as given' });
    expect(give).toBeDisabled();
    fireEvent.change(within(dlg).getByLabelText(/^Wristband code/), { target: { value: 'WB-1' } });
    fireEvent.click(within(dlg).getByLabelText(/Two identifiers confirmed/));
    fireEvent.change(within(dlg).getByLabelText(/^Medicine barcode/), { target: { value: '0123' } });
    expect(within(dlg).getByTestId('missing-step')).toHaveTextContent(/second nurse or doctor must witness/);
    fireEvent.change(within(dlg).getByLabelText(/^Witness user ID/), { target: { value: 'nurse-2' } });
    fireEvent.change(within(dlg).getByLabelText(/^Witness PIN/), { target: { value: '123456' } });
    fireEvent.click(within(dlg).getByText('Confirm witness'));
    expect(await within(dlg).findByText(/Witnessed by/)).toBeInTheDocument();
    const w = apiCalls(reqs).find((r) => r.path.endsWith('/t1/witness'))!;
    expect(w.body).toEqual({ witnessUserId: 'nurse-2', pin: '123456' });
    expect(w.headers['Idempotency-Key']).toBeTruthy();
    expect(give).not.toBeDisabled();
    fireEvent.click(give);
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/t1/administer'))).toBe(true));
    const body = apiCalls(reqs).find((r) => r.path.endsWith('/t1/administer'))!.body;
    expect(body).toMatchObject({ identificationMethod: 'wristband_scan', wristbandCode: 'WB-1', patientId: null, identityConfirmed: true, productBarcode: '0123', drugCode: null, doseValue: 5000, doseUnit: 'IU', route: 'sc', witnessToken: 'wt-123', allergyOverrideReason: null });
    expect(body).not.toHaveProperty('secondCheckerId');
    expect(await screen.findByText(/Dose recorded as given: Heparin for Marie|Dose recorded as given: Heparin/)).toBeInTheDocument();
  });

  it('allergy warning requires an override reason; an allergy stop blocks giving', async () => {
    installApi(['emar'], server(undefined, { highAlert: false, allergyLevel: 'warning', allergyMatches: ['penicillin'], allergiesRecorded: true }));
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    await openDose('t1');
    const dlg = await screen.findByTestId('dose-dialog');
    expect(await within(dlg).findByText(/Allergy warning · penicillin/)).toBeInTheDocument();
    fireEvent.change(within(dlg).getByLabelText(/^Reason the wristband was not scanned/), { target: { value: 'band missing' } });
    fireEvent.click(within(dlg).getByLabelText(/Two identifiers confirmed/));
    fireEvent.change(within(dlg).getByLabelText(/^Reason the medicine was not scanned/), { target: { value: 'no barcode' } });
    expect(within(dlg).getByRole('button', { name: 'Record as given' })).toBeDisabled();
    fireEvent.change(within(dlg).getByLabelText(/^Allergy override reason/), { target: { value: 'tolerated before, prescriber aware' } });
    expect(within(dlg).getByRole('button', { name: 'Record as given' })).not.toBeDisabled();
    cleanup(); uninstallApi();
    installApi(['emar'], server(undefined, { highAlert: false, allergyLevel: 'stop', allergyMatches: ['heparin'], allergiesRecorded: true }));
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    await openDose('t1');
    const d2 = await screen.findByTestId('dose-dialog');
    expect(await within(d2).findByText(/Allergy: do not give/)).toBeInTheDocument();
  });

  it('records not given with a translated reason and its Idempotency-Key; a refusal is shown', async () => {
    let fail = true;
    const reqs = installApi(['emar'], server((r) => (r.path.endsWith('/not-given') ? (fail ? { status: 409, body: { status: 409, detail: 'dose already recorded' } } : { status: 201, body: { ...due, status: 'held' } }) : undefined)));
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    await openDose('t1');
    const dlg = await screen.findByTestId('dose-dialog');
    fireEvent.click(within(dlg).getByRole('tab', { name: 'Not given' }));
    const sel = within(dlg).getByLabelText(/^Reason not given/) as HTMLSelectElement;
    expect([...sel.options].map((o) => o.text)).toContain('Nil by mouth (NPO)');
    fireEvent.change(sel, { target: { value: 'patient_npo' } });
    fireEvent.click(within(dlg).getByText('Record as not given'));
    expect(await within(dlg).findByText(/dose already recorded/)).toBeInTheDocument();
    fail = false;
    fireEvent.click(within(dlg).getByText('Record as not given'));
    await waitFor(() => expect(screen.queryByTestId('dose-dialog')).toBeNull());
    const posts = apiCalls(reqs).filter((r) => r.path.endsWith('/t1/not-given'));
    expect(posts).toHaveLength(2);
    expect(posts[0].body).toMatchObject({ reasonCode: 'patient_npo', note: null });
    expect(posts[0].headers['Idempotency-Key']).toBe(posts[1].headers['Idempotency-Key']);
    expect(posts[1].body).toEqual(posts[0].body);
  });

  it('retries a scheduled give with the same bedside time and key after a lost response', async () => {
    let lost = true;
    const reqs = installApi(['emar'], server((r) => {
      if (!r.path.endsWith('/administer')) return undefined;
      return lost ? { status: 503, body: { status: 503, detail: 'Receipt unavailable' } } : { status: 200, body: { ...due, status: 'given' } };
    }));
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    await openDose('t1');
    const dlg = await screen.findByTestId('dose-dialog');
    fireEvent.change(within(dlg).getByLabelText(/^Reason the wristband was not scanned/), { target: { value: 'band missing' } });
    fireEvent.click(within(dlg).getByLabelText(/Two identifiers confirmed/));
    fireEvent.change(within(dlg).getByLabelText(/^Reason the medicine was not scanned/), { target: { value: 'barcode unavailable' } });
    const give = within(dlg).getByRole('button', { name: 'Record as given' });
    await waitFor(() => expect(give).not.toBeDisabled());
    fireEvent.click(give);
    await within(dlg).findByRole('alert');
    lost = false;
    fireEvent.click(give);
    await waitFor(() => expect(screen.queryByTestId('dose-dialog')).toBeNull());
    const posts = apiCalls(reqs).filter((r) => r.path.endsWith('/administer'));
    expect(posts).toHaveLength(2);
    expect(posts[1].headers['Idempotency-Key']).toBe(posts[0].headers['Idempotency-Key']);
    expect(posts[1].body).toEqual(posts[0].body);
  });

  it('a nurse sets her own witness PIN (PUT /emar/witness-pin); prescribers see the order form', async () => {
    const reqs = installApi(['emar'], server((r) => (r.method === 'PUT' ? { status: 204, body: undefined } : undefined)));
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    fireEvent.click(await screen.findByText('Set my witness PIN'));
    const dlg = await screen.findByTestId('witness-pin-dialog');
    fireEvent.change(within(dlg).getByLabelText(/^New PIN/), { target: { value: '246810' } });
    fireEvent.change(within(dlg).getByLabelText(/^Repeat the new PIN/), { target: { value: '246810' } });
    fireEvent.click(within(dlg).getByText('Save PIN'));
    expect(await screen.findByText('Your witness PIN is saved.')).toBeInTheDocument();
    const put = apiCalls(reqs).find((r) => r.method === 'PUT')!;
    expect(put.path).toBe('/api/v1/orders-medication/emar/witness-pin');
    expect(put.body).toEqual({ pin: '246810', currentPin: null });
    cleanup(); uninstallApi();
    installApi(['emar'], server());
    render(<MedicationRounds language="en" roles={['clinician']} />);
    expect(await screen.findByTestId('emar-order-form')).toBeInTheDocument();
  });

  it('flag OFF: a clear message on the tab and no eMAR request', async () => {
    const reqs = installApi([]);
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    expect(await screen.findByText(/not switched on for this clinic/)).toBeInTheDocument();
    await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
    expect(apiCalls(reqs).filter((r) => r.path.includes('/emar'))).toHaveLength(0);
  });

  it('prescriber order: frequency + first dose + duration => the whole schedule; the safety check runs first and its findings are shown before saving', async () => {
    const reqs = installApi(['emar', 'inpatient_acute', 'orders_medication'], server((r) => {
      if (r.path.endsWith('/medication-safety/checks')) return { status: 200, body: { dataset: {}, findings: [{ type: 'interaction', severity: 'moderate', message: 'QT prolongation', codes: [] }], notChecked: [], review: '' } };
      if (r.method === 'POST' && r.path.endsWith('/emar/orders')) return { status: 201, body: { order: { ...order, id: 'o9' }, tasks: [] } };
      return undefined;
    }));
    render(<MedicationRounds language="en" roles={['clinician']} />);
    const form = await screen.findByTestId('emar-order-form');
    const set = (l: RegExp, v: string) => fireEvent.change(within(form).getByLabelText(l), { target: { value: v } });
    await within(form).findByRole('option', { name: 'Marie Ngono' });
    set(/^Patient/, 'p1');
    set(/^Drug name/, 'Artesunate');
    set(/^Drug code/, 'P01BE03');
    set(/^Dose/, '120'); set(/^Unit/, 'mg'); set(/^Route/, 'IV');
    set(/^Frequency/, 'BD');
    set(/^First dose time/, '2026-12-01T08:00');
    fireEvent.click(within(form).getByText('Check and save order'));
    expect(await within(form).findByRole('alert')).toHaveTextContent('duration');
    set(/^Duration/, '3');
    expect(within(form).getByTestId('emar-order-schedule')).toHaveTextContent('6 doses');
    fireEvent.click(within(form).getByText('Check and save order'));
    const safety = await within(form).findByTestId('emar-order-safety');
    expect(safety).toHaveTextContent('QT prolongation');
    expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))).toBe(false);
    fireEvent.click(within(form).getByText('Save order'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))).toBe(true));
    const post = apiCalls(reqs).find((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))!;
    expect(post.body.scheduledTimes).toHaveLength(6);
    expect(new Date(post.body.scheduledTimes[1]).getTime() - new Date(post.body.scheduledTimes[0]).getTime()).toBe(12 * 3600_000);
    expect(post.body).toMatchObject({ patientId: 'p1', drugName: 'Artesunate', doseValue: 120, route: 'IV', drugClass: null });
    expect(post.body.prn).toBeUndefined();
    const check = apiCalls(reqs).findIndex((r) => r.path.endsWith('/medication-safety/checks'));
    const ord = apiCalls(reqs).findIndex((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'));
    expect(check).toBeGreaterThanOrEqual(0);
    expect(check).toBeLessThan(ord);
  });

  // Changed: PRN used to send one generated time (the "first available dose"), which made an as-needed drug show as due. It now sends no time,
  // and only fixed times the prescriber adds explicitly.
  it('prescriber order: an allergy finding blocks until acknowledged; PRN sends prn, the minimum interval and no generated time', async () => {
    const reqs = installApi(['emar', 'inpatient_acute'], server((r) => (r.method === 'POST' && r.path.endsWith('/emar/orders') ? { status: 201, body: { order, tasks: [] } } : undefined)));
    const { offlineDb } = await import('../../db/offlineSqlEngine');
    vi.spyOn(offlineDb, 'getPatients').mockReturnValue([{ id: 'p1', fullName: 'Marie Ngono', age: 40, knownAllergies: ['Penicillin'] } as never]);
    render(<MedicationRounds language="en" roles={['clinician']} />);
    const form = await screen.findByTestId('emar-order-form');
    const set = (l: RegExp, v: string) => fireEvent.change(within(form).getByLabelText(l), { target: { value: v } });
    await within(form).findByRole('option', { name: 'Marie Ngono' });
    set(/^Patient/, 'p1'); set(/^Drug name/, 'Amoxicillin'); set(/^Drug code/, 'J01CA04'); set(/^Dose/, '500'); set(/^Unit/, 'mg'); set(/^Route/, 'PO');
    set(/^Frequency/, 'PRN'); set(/^Minimum interval/, '360');
    expect(within(form).queryByLabelText(/^First dose time/)).toBeNull();
    expect(within(form).getByTestId('emar-order-schedule')).toHaveTextContent('no dose is scheduled');
    fireEvent.click(within(form).getByText('Check and save order'));
    const safety = await within(form).findByTestId('emar-order-safety');
    expect(safety).toHaveTextContent('Allergy: Penicillin');
    fireEvent.click(within(form).getByText('Save order'));
    expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))).toBe(false);
    fireEvent.click(within(safety).getByRole('checkbox'));
    fireEvent.click(within(form).getByText('Save order'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))).toBe(true));
    const post = apiCalls(reqs).find((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))!;
    expect(post.body).toMatchObject({ prn: true, prnMinIntervalMinutes: 360 });
    expect(post.body.scheduledTimes).toEqual([]);
  });

  it('prescriber order: PRN with a fixed time the prescriber added sends only that time', async () => {
    const reqs = installApi(['emar', 'inpatient_acute'], server((r) => (r.method === 'POST' && r.path.endsWith('/emar/orders') ? { status: 201, body: { order, tasks: [] } } : undefined)));
    const { offlineDb } = await import('../../db/offlineSqlEngine');
    vi.spyOn(offlineDb, 'getPatients').mockReturnValue([{ id: 'p1', fullName: 'Marie Ngono', age: 40, knownAllergies: [] } as never]);
    render(<MedicationRounds language="en" roles={['clinician']} />);
    const form = await screen.findByTestId('emar-order-form');
    const set = (l: RegExp, v: string) => fireEvent.change(within(form).getByLabelText(l), { target: { value: v } });
    await within(form).findByRole('option', { name: 'Marie Ngono' });
    set(/^Patient/, 'p1'); set(/^Drug name/, 'Paracetamol'); set(/^Drug code/, 'N02BE01'); set(/^Dose/, '1'); set(/^Unit/, 'g'); set(/^Route/, 'PO');
    set(/^Frequency/, 'PRN'); set(/^Minimum interval/, '240');
    set(/^Fixed dose time/, '2026-12-01T22:00');
    fireEvent.click(within(form).getByText('Add time'));
    expect(within(form).getByTestId('emar-order-schedule')).toHaveTextContent('plus 1 fixed dose');
    fireEvent.click(within(form).getByText('Check and save order'));
    await within(form).findByTestId('emar-order-safety');
    fireEvent.click(within(form).getByText('Save order'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))).toBe(true));
    const post = apiCalls(reqs).find((r) => r.method === 'POST' && r.path.endsWith('/emar/orders'))!;
    expect(post.body.scheduledTimes).toEqual([new Date('2026-12-01T22:00').toISOString()]);
    expect(post.body).toMatchObject({ prn: true, prnMinIntervalMinutes: 240 });
  });

  const prnReady = { id: 'o5', patientId: 'p1', drugCode: 'MORPH', drugName: 'Morphine', doseValue: 5, doseUnit: 'mg', route: 'sc', prn: true, prnMinIntervalMinutes: 240, lastGivenAt: iso(-300), nextDoseAllowedAt: iso(-60) };
  const prnWait = { id: 'o6', patientId: 'p1', drugCode: 'PARA', drugName: 'Paracetamol', doseValue: 1, doseUnit: 'g', route: 'oral', prn: true, prnMinIntervalMinutes: 360, lastGivenAt: iso(-60), nextDoseAllowedAt: iso(300) };
  const prnServer = (over: (r: Req) => Reply | undefined = () => undefined, safety?: Record<string, unknown>) => server((r) => {
    const o = over(r); if (o) return o;
    if (r.path.split('?')[0].endsWith('/emar/orders') && r.path.includes('prn=true')) return { status: 200, body: [prnReady, prnWait] };
    if (r.path.split('?')[0].endsWith('/orders/o5/safety-check')) return { status: 200, body: { orderId: 'o5', patientId: 'p1', ...(safety ?? { highAlert: false, allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true }) } };
    return undefined;
  });

  it('PRN orders are listed per patient (never as due doses) with interval, last given and next allowed; inside the interval Give now is disabled with the time', async () => {
    const reqs = installApi(['emar', 'inpatient_acute'], prnServer());
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    const section = await screen.findByTestId('prn-section');
    expect(within(section).getByText('As needed (PRN)')).toBeInTheDocument();
    await waitFor(() => expect(within(section).getByTestId('prn-patient-p1')).toHaveTextContent('Marie Ngono'));
    const ready = within(section).getByTestId('prn-o5');
    expect(ready).toHaveTextContent('Morphine');
    expect(ready).toHaveTextContent('4 h');
    expect(within(ready).getByText('Now')).toBeInTheDocument();
    expect(within(ready).getByRole('button', { name: /Give now/ })).not.toBeDisabled();
    const wait = within(section).getByTestId('prn-o6');
    expect(wait).toHaveTextContent('6 h');
    const waitBtn = within(wait).getByRole('button', { name: /Allowed from/ });
    expect(waitBtn).toBeDisabled();
    expect(waitBtn).toHaveTextContent(new Date(prnWait.nextDoseAllowedAt).toLocaleString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }));
    expect(screen.queryByTestId('dose-o5')).toBeNull();
    expect(apiCalls(reqs).some((r) => r.path.includes('/emar/orders?') && r.path.includes('prn=true'))).toBe(true);
  });

  it('Give now on a high-alert PRN: PRN safety check, witness bound to the order, then POST .../prn-administrations without event time or late reason', async () => {
    const reqs = installApi(['emar', 'inpatient_acute'], prnServer((r) => {
      if (r.path.endsWith('/orders/o5/witness')) return { status: 200, body: { witnessToken: 'wt-prn', witnessUserId: 'nurse-2', expiresAt: iso(5) } };
      if (r.path.endsWith('/orders/o5/prn-administrations')) return { status: 201, body: { id: 'tp', orderId: 'o5', patientId: 'p1', scheduledAt: iso(0), status: 'given', administeredAt: iso(0) } };
      return undefined;
    }, { highAlert: true, highAlertLabel: 'Opioid', allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true }));
    render(<MedicationRounds language="en" roles={['triage_nurse']} />);
    const ready = await screen.findByTestId('prn-o5');
    fireEvent.click(within(ready).getByRole('button', { name: /Give now/ }));
    const dlg = await screen.findByTestId('dose-dialog');
    expect(await within(dlg).findByText(/High-alert medicine/)).toBeInTheDocument();
    expect(within(dlg).queryByRole('tab', { name: 'Not given' })).toBeNull();
    expect(within(dlg).queryByLabelText(/^Reason for the late dose/)).toBeNull();
    fireEvent.change(within(dlg).getByLabelText(/^Wristband code/), { target: { value: 'WB-1' } });
    fireEvent.click(within(dlg).getByLabelText(/Two identifiers confirmed/));
    fireEvent.change(within(dlg).getByLabelText(/^Medicine barcode/), { target: { value: '0456' } });
    const give = within(dlg).getByRole('button', { name: 'Record as given' });
    expect(give).toBeDisabled();
    fireEvent.change(within(dlg).getByLabelText(/^Witness user ID/), { target: { value: 'nurse-2' } });
    fireEvent.change(within(dlg).getByLabelText(/^Witness PIN/), { target: { value: '123456' } });
    fireEvent.click(within(dlg).getByText('Confirm witness'));
    expect(await within(dlg).findByText(/Witnessed by/)).toBeInTheDocument();
    fireEvent.click(give);
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/orders/o5/prn-administrations'))).toBe(true));
    const post = apiCalls(reqs).find((r) => r.path.endsWith('/orders/o5/prn-administrations'))!;
    expect(post.headers['Idempotency-Key']).toBeTruthy();
    expect(post.body).toMatchObject({ identificationMethod: 'wristband_scan', wristbandCode: 'WB-1', identityConfirmed: true, productBarcode: '0456', doseValue: 5, doseUnit: 'mg', route: 'sc', witnessToken: 'wt-prn' });
    expect(post.body).not.toHaveProperty('givenAt');
    expect(post.body).not.toHaveProperty('lateReason');
    expect(apiCalls(reqs).some((r) => r.path.endsWith('/orders/o5/safety-check'))).toBe(true);
    expect(apiCalls(reqs).some((r) => r.path.includes('/administrations/') && (r.path.endsWith('/witness') || r.path.endsWith('/administer')))).toBe(false);
    expect(await screen.findByText(/PRN dose recorded as given: Morphine/)).toBeInTheDocument();
  });

  it('PRN section in French', async () => {
    installApi(['emar'], prnServer());
    render(<MedicationRounds language="fr" roles={['triage_nurse']} />);
    const section = await screen.findByTestId('prn-section');
    expect(within(section).getByText('Si besoin (PRN)')).toBeInTheDocument();
    expect(within(within(section).getByTestId('prn-o5')).getByRole('button', { name: /Donner maintenant/ })).toBeInTheDocument();
    expect(within(within(section).getByTestId('prn-o6')).getByRole('button', { name: /Possible à partir de/ })).toBeDisabled();
    expect(within(section).getByText('Prochaine dose possible à')).toBeInTheDocument();
  });
});
