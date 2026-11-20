/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinical server panels (scores, medication safety, referrals, eMAR, paediatrics, oncology): flag OFF => nothing rendered and ZERO requests
 * to the module; flag ON => the exact calls (paths, bodies, Idempotency-Key on creates, If-Match on updates); a problem+json refusal is shown.
 */
import React from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react';
import { ClinicalScoresPanel } from '../ClinicalScoresPanel.tsx';
import { MedicationSafetyCheckPanel, MedicationSafetyDatasetsPanel, parseCodeLines } from '../MedicationSafetyPanels.tsx';
import { ReferralsPanel } from '../ReferralsPanel.tsx';
import { EmarPanel } from '../EmarPanel.tsx';
import { PaediatricsPanel, dosesFromRows } from '../PaediatricsPanel.tsx';
import { OncologyPanel } from '../OncologyPanel.tsx';
import { installApi, uninstallApi, apiCalls } from './wiringTestKit';

afterEach(() => { cleanup(); uninstallApi(); vi.restoreAllMocks(); });
const type = (label: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe('flag OFF: nothing rendered, zero module requests', () => {
  const cases: Array<[string, React.ReactElement, string]> = [
    ['scores', <ClinicalScoresPanel />, 'clinical-scores-panel'],
    ['med check', <MedicationSafetyCheckPanel />, 'med-safety-check-panel'],
    ['med datasets', <MedicationSafetyDatasetsPanel />, 'med-safety-datasets-panel'],
    ['referrals', <ReferralsPanel />, 'referrals-panel'],
    ['emar', <EmarPanel />, 'emar-panel'],
    ['paediatrics', <PaediatricsPanel />, 'paediatrics-panel'],
    ['oncology', <OncologyPanel />, 'oncology-panel'],
  ];
  for (const [name, el, id] of cases) {
    it(name, async () => {
      const reqs = installApi([]);
      render(el);
      await waitFor(() => expect(reqs.length).toBeGreaterThan(0));
      expect(screen.queryByTestId(id)).toBeNull();
      expect(apiCalls(reqs)).toHaveLength(0);
    });
  }
});

describe('ClinicalScoresPanel', () => {
  it('ON: GCS posts the typed body and shows the result and review notice', async () => {
    const reqs = installApi(['outpatient_clinical'], (r) => (r.path.endsWith('/gcs') ? { status: 200, body: { score: 'GCS', total: 15, interpretation: 'normal', review: 'Clinician review required' } } : undefined));
    render(<ClinicalScoresPanel />);
    const card = await screen.findByTestId('score-gcs');
    fireEvent.click(card.querySelector('summary')!);
    fireEvent.change(card.querySelector('input[type=number]')!, { target: { value: '4' } });
    const inputs = card.querySelectorAll('input[type=number]');
    fireEvent.change(inputs[1], { target: { value: '5' } }); fireEvent.change(inputs[2], { target: { value: '6' } });
    fireEvent.click(card.querySelector('button')!);
    expect(await screen.findByText('Clinician review required')).toBeTruthy();
    const post = apiCalls(reqs).find((r) => r.method === 'POST')!;
    expect(post.path).toBe('/api/v1/outpatient-clinical/clinical-scores/gcs');
    expect(post.body).toEqual({ eye: 4, verbal: 5, motor: 6 });
    expect(post.headers['Idempotency-Key']).toBeUndefined();
  });
  it('ON: a 403 FEATURE_NOT_ENABLED problem is shown in an alert, in French when asked', async () => {
    installApi(['outpatient_clinical'], () => ({ status: 403, body: { status: 403, detail: 'clinical_scores gate is off' } }));
    render(<ClinicalScoresPanel language="fr" />);
    const card = await screen.findByTestId('score-ckdepi');
    fireEvent.click(card.querySelector('summary')!);
    fireEvent.click(card.querySelector('button')!);
    const alert = await screen.findByRole('alert');
    expect(alert.textContent).toMatch(/Score non calculé/);
    expect(alert.textContent).toMatch(/Accès refusé/);
    expect(alert.textContent).toMatch(/clinical_scores gate is off/);
  });
});

describe('Medication safety', () => {
  it('parses code lines', () => {
    expect(parseCodeLines('RxNorm|1|2|mg\n\nATC|J01', true)).toEqual({ lines: [{ drug: { system: 'RxNorm', code: '1' }, dailyDose: 2, unit: 'mg' }, { drug: { system: 'ATC', code: 'J01' } }] });
    expect(parseCodeLines('bad', true).bad).toBe(1);
  });
  it('ON: check posts proposed/current/allergies and renders findings and the review notice', async () => {
    const reqs = installApi(['orders_medication'], (r) => (r.path.endsWith('/checks') ? { status: 200, body: { dataset: { source: 'Clinic', sourceVersion: '1', version: 3 }, findings: [{ type: 'interaction', severity: 'major', message: 'A with B', codes: [] }], notChecked: ['renal'], review: 'Clinician review required' } } : undefined));
    render(<MedicationSafetyCheckPanel />);
    await screen.findByTestId('med-safety-check-panel');
    type('Proposed drugs *', 'RxNorm|111|2|g'); type('Current medicines', 'RxNorm|222'); type('Allergies (system|code)', 'RxNorm|333'); type(/eGFR/, '45'); type('Age group', 'adult');
    fireEvent.click(screen.getByText('Check'));
    expect(await screen.findByText(/A with B/)).toBeTruthy();
    expect(screen.getByText('Clinician review required')).toBeTruthy();
    const post = apiCalls(reqs).find((r) => r.method === 'POST')!;
    expect(post.path).toBe('/api/v1/orders-medication/medication-safety/checks');
    expect(post.body).toEqual({ proposed: [{ drug: { system: 'RxNorm', code: '111' }, dailyDose: 2, unit: 'g' }], current: [{ drug: { system: 'RxNorm', code: '222' } }], allergies: [{ system: 'RxNorm', code: '333' }], egfr: 45, ageGroup: 'adult' });
  });
  it('ON: check with no proposed drug sends nothing and says so', async () => {
    const reqs = installApi(['orders_medication']);
    render(<MedicationSafetyCheckPanel />);
    await screen.findByTestId('med-safety-check-panel');
    fireEvent.click(screen.getByText('Check'));
    expect((await screen.findByRole('alert')).textContent).toMatch(/at least one proposed drug/);
    expect(apiCalls(reqs).filter((r) => r.method === 'POST')).toHaveLength(0);
  });
  it('ON: dataset import lists history, sends the JSON with an Idempotency-Key and shows a refusal', async () => {
    let status = 201;
    const reqs = installApi(['orders_medication'], (r) => {
      if (r.method === 'POST') return status === 201 ? { status: 201, body: { id: 'd1' } } : { status: 422, body: { status: 422, detail: 'dataset has no entries' } };
      return { status: 200, body: { items: [{ id: 'd0', version: 1, source: 'Clinic file', sourceVersion: '2026', licence: 'clinic-licensed', entryCount: 12, active: true }] } };
    });
    render(<MedicationSafetyDatasetsPanel />);
    expect(await screen.findByText(/Clinic file 2026/)).toBeTruthy();
    type('Dataset JSON *', '{"source":"x"');
    fireEvent.click(screen.getByText('Import dataset'));
    expect((await screen.findByRole('alert')).textContent).toMatch(/not valid JSON/);
    type('Dataset JSON *', '{"source":"x"}');
    status = 422;
    fireEvent.click(screen.getByText('Import dataset'));
    expect(await screen.findByText(/dataset has no entries/)).toBeTruthy();
    status = 201;
    fireEvent.click(screen.getByText('Import dataset'));
    await waitFor(() => expect(screen.getByRole('status').textContent).toMatch(/Dataset imported/));
    const posts = apiCalls(reqs).filter((r) => r.method === 'POST');
    expect(posts[0].path).toBe('/api/v1/orders-medication/medication-safety/datasets');
    expect(posts[0].body).toEqual({ source: 'x' });
    expect(posts[0].headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(posts[1].headers['Idempotency-Key']).toBe(posts[0].headers['Idempotency-Key']);
  });
});

describe('ReferralsPanel', () => {
  const ref = { id: 'r1', patientId: 'p1', reason: 'cardiology review', priority: 'routine', workflowStatus: 'requested', version: 4, status: 'active', intent: 'order' };
  it('ON: lists, requests with an Idempotency-Key and accepts with If-Match', async () => {
    const reqs = installApi(['referrals'], (r) => {
      if (r.method === 'POST') return { status: 201, body: ref };
      if (r.path.startsWith('/api/v1/outpatient-clinical/referral-directory')) return { status: 200, body: [] };
      return { status: 200, body: [ref] };
    });
    render(<ReferralsPanel />);
    expect(await screen.findByText(/cardiology review/)).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: /Accept\s*r1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/accept'))).toBe(true));
    const acc = apiCalls(reqs).find((r) => r.path.endsWith('/accept'))!;
    expect(acc.path).toBe('/api/v1/outpatient-clinical/referrals/r1/accept');
    expect(acc.headers['If-Match']).toBe('4');
    type('Patient ID *', 'p2'); type('Reason *', 'ENT opinion');
    fireEvent.click(screen.getByText('Request referral'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path === '/api/v1/outpatient-clinical/referrals' && r.method === 'POST')).toBe(true));
    const post = apiCalls(reqs).find((r) => r.path === '/api/v1/outpatient-clinical/referrals' && r.method === 'POST')!;
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ patientId: 'p2', reason: 'ENT opinion', intent: 'order', priority: 'routine' });
  });
  it('ON: a stale version (412) is explained', async () => {
    installApi(['referrals'], (r) => (r.method === 'POST' ? { status: 412, body: { status: 412, detail: 'version mismatch' } } : r.path.includes('directory') ? { status: 200, body: [] } : { status: 200, body: [ref] }));
    render(<ReferralsPanel />);
    fireEvent.click(await screen.findByRole('button', { name: /Accept\s*r1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/changed by someone else/);
  });
});

describe('ReferralsPanel worklist and counter-referral', () => {
  it('ON: shows incoming referrals and sends a typed counter-referral with an Idempotency-Key', async () => {
    const acc = { id: 'r7', patientId: 'p1', reason: 'renal opinion', priority: 'routine', workflowStatus: 'accepted', version: 2, status: 'active', intent: 'order' };
    const inc = { id: 'w1', patientId: 'p9', reason: 'incoming', priority: 'urgent', workflowStatus: 'requested', version: 1, status: 'active', intent: 'order', targetService: 'synthetic-service' };
    const reqs = installApi(['referrals'], (r) => {
      if (r.method === 'POST') return { status: 201, body: { id: 'n1', referralId: 'r7', noteType: 'treatment_plan', body: 'x', authorId: 'u', createdAt: '2026-01-01T00:00:00Z' } };
      if (r.path.startsWith('/api/v1/outpatient-clinical/referral-directory')) return { status: 200, body: [] };
      if (r.path.startsWith('/api/v1/outpatient-clinical/referrals/worklist')) return { status: 200, body: { items: [inc], nextCursor: null } };
      return { status: 200, body: [acc] };
    });
    render(<ReferralsPanel />);
    expect(await screen.findByText('synthetic-service')).toBeTruthy();
    fireEvent.click(await screen.findByRole('button', { name: /Counter-referral\s*r7/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/note field/);
    type(/^Note for decline/, 'synthetic plan');
    fireEvent.change(screen.getByLabelText(/Counter-referral type/), { target: { value: 'treatment_plan' } });
    fireEvent.click(screen.getByRole('button', { name: /Counter-referral\s*r7/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    const post = apiCalls(reqs).find((r) => r.method === 'POST')!;
    expect(post.path).toBe('/api/v1/outpatient-clinical/referrals/r7/counter-referral');
    expect(post.body).toEqual({ noteType: 'treatment_plan', body: 'synthetic plan' });
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
  });
});

describe('ReferralsPanel patient switch', () => {
  it('ON: a new patient reloads the list for that patient and the new referral goes to that patient', async () => {
    const mk = (pid: string, reason: string) => ({ id: `r-${pid}`, patientId: pid, reason, priority: 'routine', workflowStatus: 'requested', version: 1, status: 'active', intent: 'order' });
    const reqs = installApi(['referrals'], (r) => {
      if (r.method === 'POST') return { status: 201, body: mk('p2', 'new') };
      if (r.path.startsWith('/api/v1/outpatient-clinical/referral-directory')) return { status: 200, body: [] };
      return { status: 200, body: [r.path.includes('patientId=p2') ? mk('p2', 'renal review') : mk('p1', 'cardiology review')] };
    });
    const { rerender } = render(<ReferralsPanel patientId="p1" />);
    expect(await screen.findByText(/cardiology review/)).toBeTruthy();
    rerender(<ReferralsPanel patientId="p2" />);
    expect(await screen.findByText(/renal review/)).toBeTruthy();
    expect(screen.queryByText(/cardiology review/)).toBeNull();
    type(/^Reason/, 'follow-up');
    fireEvent.click(screen.getByText('Request referral'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    expect(apiCalls(reqs).find((r) => r.method === 'POST')!.body.patientId).toBe('p2');
  });
});

describe('EmarPanel', () => {
  it('ON: gives a due dose with the order details and second checker; records not-given with a reason', async () => {
    const task = { id: 't1', orderId: 'o1', patientId: 'p1', scheduledAt: '2026-01-01T08:00:00Z', status: 'scheduled' };
    const order = { id: 'o1', patientId: 'p1', drugCode: 'AMOX', drugName: 'Amoxicillin', doseValue: 500, doseUnit: 'mg', route: 'oral' };
    const reqs = installApi(['emar'], (r) => {
      if (r.method === 'POST') return { status: 200, body: task };
      if (r.path.includes('/administrations')) return { status: 200, body: [task] };
      if (r.path.includes('/orders')) return { status: 200, body: [order] };
      return { status: 200, body: [] };
    });
    render(<EmarPanel />);
    expect(await screen.findByText('Amoxicillin')).toBeTruthy();
    type('Second checker ID (high-alert)', 'nurse2');
    // C-02 bedside checks: without them the dose is refused in the browser and nothing is sent
    fireEvent.click(screen.getByRole('button', { name: /Give\s*t1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Scan the wristband/);
    type('Wristband code (scan)', 'WB-P1');
    fireEvent.click(screen.getByRole('button', { name: /Give\s*t1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Confirm two patient identifiers/);
    fireEvent.click(screen.getByLabelText('Two identifiers confirmed with the patient'));
    fireEvent.click(screen.getByRole('button', { name: /Give\s*t1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Scan the medication barcode/);
    expect(apiCalls(reqs).some((r) => r.path.endsWith('/administer'))).toBe(false);
    type('Medication barcode (scan)', '0123456789012');
    fireEvent.click(screen.getByRole('button', { name: /Give\s*t1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/administer'))).toBe(true));
    const give = apiCalls(reqs).find((r) => r.path.endsWith('/administer'))!;
    expect(give.path).toBe('/api/v1/orders-medication/emar/administrations/t1/administer');
    expect(give.body).toEqual({ identificationMethod: 'wristband_scan', wristbandCode: 'WB-P1', patientId: 'p1', identificationOverrideReason: null, identityConfirmed: true,
      productBarcode: '0123456789012', productOverrideReason: null, drugCode: 'AMOX', doseValue: 500, doseUnit: 'mg', route: 'oral', secondCheckerId: 'nurse2', lateReason: null });
    expect(give.headers['Idempotency-Key']).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: /Hold\s*t1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/Choose a reason/);
    type('Not-given reason', 'patient_npo');
    fireEvent.click(screen.getByRole('button', { name: /Hold\s*t1/ }));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/not-given'))).toBe(true));
    expect(apiCalls(reqs).find((r) => r.path.endsWith('/not-given'))!.body).toEqual({ status: 'held', reasonCode: 'patient_npo', note: null });
    expect(apiCalls(reqs).find((r) => r.path.endsWith('/not-given'))!.headers['Idempotency-Key']).toBeTruthy();
  });
  it('ON: a refused dose (409) is shown', async () => {
    const task = { id: 't1', orderId: 'o1', patientId: 'p1', scheduledAt: 'x', status: 'scheduled' };
    installApi(['emar'], (r) => (r.method === 'POST' ? { status: 409, body: { status: 409, detail: 'second checker required' } } : r.path.includes('/administrations') ? { status: 200, body: [task] } : r.path.includes('/orders') ? { status: 200, body: [{ id: 'o1', drugCode: 'D', doseValue: 1, doseUnit: 'mg', route: 'iv', patientId: 'p1' }] } : { status: 200, body: [] }));
    render(<EmarPanel />);
    await screen.findByText('o1');
    type('Reason wristband not scanned', 'band missing, re-banding requested');
    fireEvent.click(screen.getByLabelText('Two identifiers confirmed with the patient'));
    type('Reason medication not scanned', 'pack has no barcode');
    fireEvent.click(screen.getByRole('button', { name: /Give\s*t1/ }));
    expect((await screen.findByRole('alert')).textContent).toMatch(/second checker required/);
  });
});

describe('PaediatricsPanel', () => {
  it('builds given doses from structured rows', () => {
    expect(dosesFromRows([{ vaccine: 'BCG', dose: '1', date: '2026-01-02' }, { vaccine: '', dose: '', date: '' }]).given).toEqual([{ vaccineCode: 'BCG', doseNumber: 1, givenOn: '2026-01-02' }]);
    expect(Object.keys(dosesFromRows([{ vaccine: 'BCG', dose: 'x', date: '2026' }]).errors)).toEqual(['row0-dose', 'row0-date']);
  });
  it('ON: z-score and immunisation assessment call the right endpoints', async () => {
    const reqs = installApi(['neonatal'], (r) => (r.method === 'POST' ? { status: 200, body: { zScore: -1.2, doses: [] } } : { status: 200, body: { items: [{ id: 's1', kind: 'growth_lms', indicator: 'weight_for_age', sex: 'male', source: 'Clinic WHO import', version: '1', rowCount: 10, active: true }] } }));
    render(<PaediatricsPanel />);
    expect((await screen.findAllByText(/Clinic WHO import/)).length).toBeGreaterThan(0);
    const z = screen.getByTestId('paed-zscore'); fireEvent.click(z.querySelector('summary')!);
    const sel = z.querySelectorAll('select'); fireEvent.change(sel[0], { target: { value: 'weight_for_age' } }); fireEvent.change(sel[1], { target: { value: 'male' } });
    const inp = z.querySelectorAll('input'); fireEvent.change(inp[0], { target: { value: '2025-01-01' } }); fireEvent.change(inp[1], { target: { value: '2025-07-01' } }); fireEvent.change(inp[2], { target: { value: '7.5' } });
    fireEvent.click(z.querySelector('button')!);
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/growth-zscores'))).toBe(true));
    expect(apiCalls(reqs).find((r) => r.path.endsWith('/growth-zscores'))!.body).toEqual({ indicator: 'weight_for_age', sex: 'male', dateOfBirth: '2025-01-01', measuredOn: '2025-07-01', value: 7.5 });
    const e = screen.getByTestId('paed-epi'); fireEvent.click(e.querySelector('summary')!);
    const ei = e.querySelectorAll('input'); fireEvent.change(ei[0], { target: { value: '2025-01-01' } }); fireEvent.change(ei[1], { target: { value: '2025-07-01' } });
    fireEvent.change(screen.getByLabelText('Vaccine 1'), { target: { value: 'BCG' } });
    fireEvent.change(screen.getByLabelText('Dose number 1'), { target: { value: '1' } });
    fireEvent.change(screen.getByLabelText('Date given 1'), { target: { value: '2025-01-02' } });
    fireEvent.click(screen.getByText('Assess'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.endsWith('/immunisation-assessments'))).toBe(true));
    expect(apiCalls(reqs).find((r) => r.path.endsWith('/immunisation-assessments'))!.body).toEqual({ dateOfBirth: '2025-01-01', asOf: '2025-07-01', given: [{ vaccineCode: 'BCG', doseNumber: 1, givenOn: '2025-01-02' }] });
  });
});

describe('OncologyPanel', () => {
  it('ON: ICD-O check is a GET with both codes; staging create carries an Idempotency-Key', async () => {
    const tnm = { id: 'tnm1', kind: 'tnm_grouping', siteCode: 'breast', stagingSystem: 'AJCC', edition: '8', source: 'Clinic', rowCount: 9, active: true };
    const reqs = installApi(['oncology'], (r) => {
      if (r.method === 'POST') return { status: 201, body: { id: 'st1', stageGroup: 'IIA' } };
      if (r.path.includes('icdo-validation')) return { status: 200, body: { valid: true } };
      return { status: 200, body: { items: [tnm] } };
    });
    render(<OncologyPanel />);
    await screen.findByText(/breast AJCC 8/);
    const c = screen.getByTestId('onc-icdo'); fireEvent.click(c.querySelector('summary')!);
    const ci = c.querySelectorAll('input'); fireEvent.change(ci[0], { target: { value: 'C50.9' } }); fireEvent.change(ci[1], { target: { value: '8500/3' } });
    fireEvent.click(c.querySelector('button')!);
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.path.includes('icdo-validation'))).toBe(true));
    expect(apiCalls(reqs).find((r) => r.path.includes('icdo-validation'))!.path).toBe('/api/v1/specialties/oncology/icdo-validation?topography=C50.9&morphology=8500%2F3');
    type('Facility ID *', 'f1'); type('Patient ID *', 'p1'); type('TNM reference', 'tnm1'); type('T *', 'T2'); type('N *', 'N0'); type('M *', 'M0'); type('Staged on *', '2026-02-02');
    fireEvent.click(screen.getByText('Record staging'));
    await waitFor(() => expect(apiCalls(reqs).some((r) => r.method === 'POST')).toBe(true));
    const post = apiCalls(reqs).find((r) => r.method === 'POST')!;
    expect(post.path).toBe('/api/v1/specialties/oncology/staging-records');
    expect(post.headers['Idempotency-Key']).toMatch(/\S{8,}/);
    expect(post.body).toMatchObject({ facilityId: 'f1', patientId: 'p1', tnmReferenceId: 'tnm1', basis: 'clinical', t: 'T2', n: 'N0', m: 'M0', stagedOn: '2026-02-02' });
  });
});
