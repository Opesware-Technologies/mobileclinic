/**
 * Patient-bound clinical forms screen (D800-D819): registry re-derived from the contract, sidebar section, render, behaviour and refusal paths
 * for each wire shape (clinical / specialty / staged / inbox), English and French. Synthetic data only.
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { readFileSync, mkdtempSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { ClinicalFormsScreen } from '../ClinicalFormsScreen.tsx';
import { Sidebar } from '../Sidebar.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import {
  CLINICAL_MODULES, getClinicalModule, offeredStep, stepNeedsOutcome, stepNeedsSignatories, rowIsLocked, kindNeedsPatient, canWithdraw, type ClinicalRow,
} from '../../api/clinicalApi';
import { enabledClinicalModules } from '../../api/useClinicalModules';
import { CLINICAL_MODULE_NAMES, CLIN_FR_KEYS, clinT } from '../../i18n/clinicalScreens';
import { REG_FR_KEYS } from '../../i18n/registerScreens';
import { installMockApi, page, problem, type Req } from './apiMock';

afterEach(() => configureApiRuntime(null));

const spec = JSON.parse(readFileSync('openapi/opes-v1.json', 'utf8'));
const ALL = CLINICAL_MODULES.map((m) => m.module);

describe('registry (re-derived from openapi/opes-v1.json)', () => {
  it('lists exactly the 17 patient-bound clinical modules, each with an English and French blueprint title', () => {
    expect(ALL.sort()).toEqual(['anatomic_pathology', 'blood_bank', 'cardiology', 'clinician_inbox', 'consent', 'dental', 'emergency', 'ent', 'neonatal', 'nephrology',
      'neurology', 'oncology', 'ophthalmology', 'procedure_diagnostics', 'behavioural_health', 'rehabilitation', 'theatre'].sort());
    for (const m of CLINICAL_MODULES) {
      expect(CLINICAL_MODULE_NAMES[m.module].number).toBe(m.number);
      expect(CLINICAL_MODULE_NAMES[m.module].fr).not.toBe('');
    }
  });

  it('every English title is the blueprint title of that module number', () => {
    const md = readFileSync('OPES_Health_Platform_—_Master_Blueprint_of_Modules,_Forms_&_Reports.md', 'utf8');
    for (const [key, n] of Object.entries(CLINICAL_MODULE_NAMES)) {
      const row = md.split('\n').find((l) => l.startsWith(`| ${n.number} |`));
      expect(row, key).toBeTruthy();
      expect(row!.split('|')[2].replace('★', '').replace(/\s+/g, ' ').trim()).toBe(n.en);
    }
  });

  it('every collection, kind list, status list, step operation, outcome and report is what the contract says', () => {
    const q = (op: any, name: string) => (op.parameters ?? []).find((p: any) => p.name === name)?.schema;
    for (const m of CLINICAL_MODULES) {
      for (const c of m.collections) {
        const list = spec.paths[c.path].get;
        const post = spec.paths[c.path].post;
        const reqSchema = spec.components.schemas[post.requestBody.content['application/json'].schema.$ref.split('/').pop()];
        if (c.shape !== 'inbox') expect(c.kinds, `${m.module}/${c.id} kinds`).toEqual(reqSchema.properties[c.kindParam!].enum);
        const sp = c.statusParam ? q(list, c.statusParam) : null;
        expect(c.statuses, `${m.module}/${c.id} statuses`).toEqual(sp?.enum ?? []);
        expect(c.update).toBe(!!spec.paths[`${c.path}/{id}`].put);
        const step = ['transition', 'advance', 'sign'].find((s) => spec.paths[`${c.path}/{id}/${s}`]) ?? null;
        expect(c.step, `${m.module}/${c.id} step`).toBe(step);
        expect(c.withdraw).toBe(!!spec.paths[`${c.path}/{id}/withdraw`]);
        expect(c.linkedPatient).toBe('linkedPatientId' in reqSchema.properties);
        expect(c.regimenLink).toBe('regimenId' in reqSchema.properties);
        if (c.step === 'transition') {
          const d: string = spec.paths[`${c.path}/{id}/transition`].post.description;
          for (const o of c.outcomes) expect(d).toContain(o);
          expect(d).toContain(c.statuses.join(' -> '));
        }
      }
      if (m.report) expect(spec.paths[m.report.path]?.get, m.module).toBeTruthy();
      if (m.regimens) expect(spec.paths[m.regimens].post).toBeTruthy();
    }
  });

  it('every operation the screen can send exists in the contract (no invented endpoint)', () => {
    for (const m of CLINICAL_MODULES) for (const c of m.collections) {
      expect(spec.paths[c.path].get && spec.paths[c.path].post, c.path).toBeTruthy();
      if (c.step === 'sign') expect(spec.paths[`${c.path}/{id}/sign`].post).toBeTruthy();
    }
  });

  it('the committed registry equals what scripts/generate-clinical-modules.py derives now', () => {
    let out: string;
    try {
      const f = join(mkdtempSync(join(tmpdir(), 'clin-')), 'out.ts');
      execFileSync('python3', ['scripts/generate-clinical-modules.py', f], { stdio: 'pipe' });
      out = readFileSync(f, 'utf8');
    } catch (e: any) { if (e?.code === 'ENOENT') return; throw e; }
    expect(out).toBe(readFileSync('src/api/clinicalModules.generated.ts', 'utf8'));
  });

  it('every flag the screens read is a real api.<module> flag name of the contract descriptions or of the specialty controllers', () => {
    const text = JSON.stringify(spec);
    for (const k of ['consent', 'clinician_inbox', 'anatomic_pathology', 'procedure_diagnostics', 'blood_bank', 'emergency', 'theatre', 'neonatal']) expect(text).toContain(`Flag api.${k}`);
    for (const k of ['dental', 'ophthalmology', 'ent']) expect(text).toContain(`flag api.${k}`);
  });
});

describe('French strings', () => {
  it('every sentence passed to t() in the clinical components has a French entry', () => {
    const known = new Set([...CLIN_FR_KEYS, ...REG_FR_KEYS]);
    const missing: string[] = [];
    for (const f of ['ClinicalFormsScreen', 'ClinicalRecordForm', 'ClinicalReports', 'ClinicalPatientPicker']) {
      const src = readFileSync(`src/components/${f}.tsx`, 'utf8');
      for (const m of src.matchAll(/\bt\('([^']+)'\)/g)) if (!known.has(m[1])) missing.push(m[1]);
      for (const m of src.matchAll(/\bt\([^()]*\? '([^']+)' : '([^']+)'\)/g)) for (const s of [m[1], m[2]]) if (!known.has(s)) missing.push(s);
    }
    expect(missing).toEqual([]);
    expect(clinT('fr')('Clinical modules')).toBe('Modules cliniques');
    expect(clinT('fr')('Conflict (409): the server refused this change.')).toMatch(/Conflit/);
  });
});

describe('pure helpers (server flows, never invented)', () => {
  const row = (o: Partial<ClinicalRow>): ClinicalRow => ({ id: 'r', kind: 'k', status: null, patientId: 'p', facilityId: 'f', answers: {}, notes: null, version: 1, signatories: [], ...o });
  const theatre = getClinicalModule('theatre')!.collections.find((c) => c.id === 'cases')!;
  const ed = getClinicalModule('emergency')!.collections.find((c) => c.id === 'visits')!;
  const consent = getClinicalModule('consent')!.collections[0];
  const inbox = getClinicalModule('clinician_inbox')!.collections[0];
  it('theatre case: booked -> pre_op -> safety_checklist -> operation -> pacu -> transferred; one step, outcome only on the last', () => {
    expect(offeredStep(theatre, row({ status: 'booked' }))).toBe('pre_op');
    expect(offeredStep(theatre, row({ status: 'pacu' }))).toBe('transferred');
    expect(offeredStep(theatre, row({ status: 'transferred' }))).toBeNull();
    expect(stepNeedsOutcome(theatre, 'transferred')).toBe(true);
    expect(stepNeedsOutcome(theatre, 'pacu')).toBe(false);
    expect(theatre.outcomes).toEqual(['ward', 'home']);
  });
  it('ED visit: arrival -> triage -> bay -> treatment -> disposition with the five outcomes', () => {
    expect(ed.statuses).toEqual(['arrival', 'triage', 'bay', 'treatment', 'disposition']);
    expect(offeredStep(ed, row({ status: 'treatment' }))).toBe('disposition');
    expect(ed.outcomes).toEqual(['discharge', 'admit', 'theatre', 'transfer', 'death']);
  });
  it('forms without a flow (blood bank, neonatal, specialties) get no step', () => {
    for (const k of ['blood_bank', 'neonatal', 'dental', 'cardiology']) for (const c of getClinicalModule(k)!.collections) expect(offeredStep(c, row({ status: null }))).toBeNull();
  });
  it('consent: shown -> explained -> signed needs signatories; a signed record is locked and can be withdrawn once; a withdrawn one has no step', () => {
    expect(offeredStep(consent, row({ status: 'shown' }))).toBe('explained');
    expect(stepNeedsSignatories(consent, 'signed')).toBe(true);
    expect(stepNeedsSignatories(consent, 'explained')).toBe(false);
    const signed = row({ status: 'signed', signedAt: '2026-11-14T08:00:00Z' });
    expect(offeredStep(consent, signed)).toBeNull();
    expect(rowIsLocked(signed)).toBe(true);
    expect(canWithdraw(consent, signed)).toBe(true);
    expect(canWithdraw(consent, { ...signed, withdrawnAt: '2026-11-14T09:00:00Z' })).toBe(false);
    expect(offeredStep(consent, row({ status: 'shown', withdrawnAt: 'x' }))).toBeNull();
  });
  it('inbox: sign is offered while pending or escalated only', () => {
    expect(offeredStep(inbox, row({ status: 'pending' }))).toBe('signed');
    expect(offeredStep(inbox, row({ status: 'escalated' }))).toBe('signed');
    expect(offeredStep(inbox, row({ status: 'signed' }))).toBeNull();
  });
  it('a patient is optional only for the facility-level logs the contract names', () => {
    expect(kindNeedsPatient(getClinicalModule('oncology')!.collections[0], 'chemotherapy_spill_cleanup_checklist')).toBe(false);
    expect(kindNeedsPatient(getClinicalModule('oncology')!.collections[0], 'tnm_staging')).toBe(true);
    expect(kindNeedsPatient(getClinicalModule('nephrology')!.collections[0], 'dialysis_water_quality_log')).toBe(false);
    expect(kindNeedsPatient(getClinicalModule('procedure_diagnostics')!.collections[0], 'endoscope_reprocessing_log')).toBe(false);
    expect(kindNeedsPatient(getClinicalModule('blood_bank')!.collections[0], 'blood_unit')).toBe(false);
    expect(kindNeedsPatient(theatre, 'theatre_case')).toBe(true);
    expect(kindNeedsPatient(getClinicalModule('behavioural_health')!.collections[0], 'segregated_psychotherapy_note')).toBe(true);
  });
});

// ------------------------------------------------------------------ sidebar

describe('Sidebar "Clinical modules"', () => {
  it('lists only modules whose flag is ON (blueprint order, EN and FR); OFF modules are absent and no request goes to them', async () => {
    const reqs = installMockApi({ theatre: true, consent: true, emergency: false }, {});
    const { rerender } = render(<Sidebar currentTab="triage" onSelectTab={() => {}} language="en" role="clinician" />);
    expect(await screen.findByText('Clinical modules')).toBeInTheDocument();
    const consent = screen.getByRole('button', { name: 'Consent & e-Signature Management' });
    const theatre = screen.getByRole('button', { name: 'Operating Theatre, Anaesthesia & Surgery' });
    expect(consent.compareDocumentPosition(theatre) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Emergency Department' })).toBeNull();
    rerender(<Sidebar currentTab="triage" onSelectTab={() => {}} language="fr" role="clinician" />);
    expect(await screen.findByText('Modules cliniques')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Bloc opératoire, anesthésie et chirurgie' })).toBeInTheDocument();
    expect(reqs.filter((r) => !r.path.startsWith('/api/v1/platform/api-flags'))).toHaveLength(0);
  });
  it('no section when no clinical flag is ON, and none for a role that may not read (platform staff)', async () => {
    installMockApi({ patient_access: true, theatre: true }, {});
    const { rerender } = render(<Sidebar currentTab="triage" onSelectTab={() => {}} language="en" role="admin" />);
    expect(await screen.findByText('Clinical modules')).toBeInTheDocument();
    rerender(<Sidebar currentTab="triage" onSelectTab={() => {}} language="en" role="saas_admin" />);
    await new Promise((r) => setTimeout(r, 30));
    expect(screen.queryByText('Clinical modules')).toBeNull();
    expect(enabledClinicalModules({ patient_access: true }, 'admin')).toEqual([]);
  });
});

// ------------------------------------------------------------------ screens

const patient = (id = 'p-1', name = 'Synthetic Patient One') => ({ id, clinicNumber: 'MC-0001', fullName: name, facilityId: 'fac-1', age: 30, gender: 'female', phone: '+237 600 000 000', village: 'Synthetic Village', registeredAt: '2026-11-01T10:00:00Z', version: 1 });
const PA = '/api/v1/patient-access/patients';
const TH = '/api/v1/inpatient-acute/theatre';
const rec = (o: Record<string, unknown> = {}) => ({
  id: 'th-1', facilityId: 'fac-1', patientId: 'p-1', kind: 'theatre_case', reference: 'CASE-1', status: 'booked', outcome: null, answers: { room: 'A' }, notes: null,
  recordedBy: 'u', recordedAt: '2026-11-14T08:00:00Z', updatedBy: 'u', updatedAt: '2026-11-14T08:00:00Z', version: 3, ...o,
});

async function pickPatient(name = 'Synthetic Patient One') {
  const screenPicker = screen.getByTestId(/-screen-picker$/);
  const search = await within(screenPicker).findByRole('button', { name: 'Search patients' });
  fireEvent.change(within(screenPicker).getByRole('textbox'), { target: { value: 'Synthetic' } });
  fireEvent.click(search);
  fireEvent.click(await within(screenPicker).findByRole('button', { name: new RegExp(name) }));
  await within(screenPicker).findByTestId(/-screen-selected$/);
}

describe('flag OFF and role gates', () => {
  it('flag OFF: explains it, shows no controls and sends no module request', async () => {
    const reqs = installMockApi({}, {});
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" />);
    expect(await screen.findByText(/not enabled for your clinic/)).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => r.path.startsWith(TH))).toHaveLength(0);
    expect(screen.queryByRole('tablist')).toBeNull();
  });
  it('platform staff (saas_admin) cannot open a clinical module even with the flag ON: no request to it', async () => {
    const reqs = installMockApi({ theatre: true }, {});
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="saas_admin" />);
    expect(await screen.findByText(/role cannot open this module/)).toBeInTheDocument();
    expect(reqs.filter((r) => r.path.startsWith(TH))).toHaveLength(0);
  });
});

describe('clinical shape (theatre)', () => {
  const routes = (extra: Record<string, any> = {}) => ({
    [`GET ${PA}`]: () => page([patient()]),
    [`GET ${TH}/cases`]: (r: Req) => (r.url.includes('cursor=c2') ? page([rec({ id: 'th-2', reference: 'CASE-2' })]) : { status: 200, body: { items: [rec()], nextCursor: 'c2' } }),
    [`GET ${TH}/form-records`]: () => page([]),
    ...extra,
  });

  it('picks a patient with the typed patient client, lists that patient\'s cases with the cursor, filters by status', async () => {
    const reqs = installMockApi({ theatre: true, patient_access: true }, routes());
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" />);
    expect(await screen.findByText('CASE-1')).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Records' })).toBeInTheDocument();
    await pickPatient();
    await waitFor(() => expect(reqs.some((r) => r.path.startsWith(`${TH}/cases`) && r.url.includes('patientId=p-1'))).toBe(true));
    expect(reqs.some((r) => r.path.startsWith(PA) && r.url.includes('q=Synthetic'))).toBe(true);
    fireEvent.click(await screen.findByRole('button', { name: 'Load more' }));
    expect(await screen.findByText('CASE-2')).toBeInTheDocument();
    expect(screen.getByText('CASE-1')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Filter by status'), { target: { value: 'pacu' } });
    await waitFor(() => expect(reqs.some((r) => r.url.includes('status=pacu'))).toBe(true));
  });

  it('create: needs a patient; reuses the Idempotency-Key after a refused attempt, new key for new input; body is the contract shape', async () => {
    let attempt = 0;
    const reqs = installMockApi({ theatre: true, patient_access: true }, routes({
      [`GET ${TH}/cases`]: () => page([]),
      [`POST ${TH}/cases`]: () => (++attempt === 1 ? problem(422, 'answers must be a JSON object (synthetic)') : { status: 201, body: rec({ id: 'th-9', reference: 'NEW-1', version: 1 }) }),
    }));
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" />);
    await screen.findByRole('button', { name: 'New record' });
    await pickPatient();
    fireEvent.click(screen.getByRole('button', { name: 'New record' }));
    const form = screen.getByTestId('clin-form');
    fireEvent.change(within(form).getByLabelText('Reference'), { target: { value: 'NEW-1' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Add field' }));
    const kv = within(form).getByTestId('clin-kv-row');
    fireEvent.change(within(kv).getByLabelText('Field name'), { target: { value: 'asa' } });
    fireEvent.change(within(kv).getByLabelText('Value'), { target: { value: '2' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/422.*answers must be a JSON object/);
    fireEvent.click(within(screen.getByTestId('clin-form')).getByRole('button', { name: 'Create record' }));
    expect(await screen.findByText('Record created.')).toBeInTheDocument();
    const posts = reqs.filter((r) => r.method === 'POST' && r.path === `${TH}/cases`);
    expect(posts).toHaveLength(2);
    expect(posts[0].headers['Idempotency-Key']).toBeTruthy();
    expect(posts[1].headers['Idempotency-Key']).toBe(posts[0].headers['Idempotency-Key']);
    expect(posts[1].body).toEqual({ kind: 'theatre_case', patientId: 'p-1', facilityId: null, notes: null, answers: { asa: '2' }, reference: 'NEW-1' });
  });

  it('a form kind that needs a patient is stopped before any request when no patient is chosen', async () => {
    const reqs = installMockApi({ theatre: true }, routes({ [`GET ${TH}/cases`]: () => page([]) }));
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('button', { name: 'New record' }));
    fireEvent.click(within(screen.getByTestId('clin-form')).getByRole('button', { name: 'Create record' }));
    expect(await screen.findByText(/Choose a patient first/)).toBeInTheDocument();
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);
  });

  it('edit sends If-Match with the version the user saw; a 412 is shown as "changed by someone else" and the form stays open', async () => {
    let n = 0;
    const reqs = installMockApi({ theatre: true }, routes({
      [`GET ${TH}/cases`]: () => page([rec()]),
      [`PUT ${TH}/cases/th-1`]: () => (++n === 1 ? problem(412, 'If-Match does not match the current version 4') : { status: 200, body: rec({ version: 4, answers: { room: 'B' } }) }),
    }));
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('button', { name: /^Edit/ }));
    const form = screen.getByTestId('clin-form');
    fireEvent.change(within(form).getByLabelText('Value'), { target: { value: 'B' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Save changes' }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/changed by someone else.*current version 4/);
    expect(screen.getByTestId('clin-form')).toBeInTheDocument();
    fireEvent.click(within(screen.getByTestId('clin-form')).getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('Record saved.')).toBeInTheDocument();
    const puts = reqs.filter((r) => r.method === 'PUT');
    expect(puts[0].headers['If-Match']).toBe('3');
    expect(puts[0].body).toEqual({ reference: 'CASE-1', answers: { room: 'B' }, notes: null });
  });

  it('status button is only the NEXT state, sent with If-Match; the last state asks for an outcome (ward or home) first; a 409 is readable', async () => {
    let cur = rec({ status: 'operation' });
    const reqs = installMockApi({ theatre: true }, routes({
      [`GET ${TH}/cases`]: () => page([cur]),
      [`POST ${TH}/cases/th-1/transition`]: (r: Req) => {
        if (r.body.to === 'pacu') { cur = rec({ status: 'pacu', version: 4 }); return { status: 200, body: cur }; }
        if (r.body.outcome === 'ward') return problem(409, 'record is already in its final state (synthetic)');
        return { status: 200, body: rec({ status: 'transferred', outcome: r.body.outcome, version: 5 }) };
      },
    }));
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" />);
    const next = await screen.findByRole('button', { name: /Move to Pacu/ });
    expect(screen.queryByRole('button', { name: /Move to Transferred/ })).toBeNull();
    fireEvent.click(next);
    await screen.findByText('Moved to Pacu.');
    expect(reqs.find((r) => r.path.endsWith('/transition'))!.headers['If-Match']).toBe('3');
    expect(reqs.find((r) => r.path.endsWith('/transition'))!.body).toEqual({ to: 'pacu' });
    fireEvent.click(await screen.findByRole('button', { name: /Move to Transferred/ }));
    const sf = screen.getByTestId('clin-step-form');
    fireEvent.click(within(sf).getByRole('button', { name: 'Confirm' }));
    expect(within(sf).getByRole('alert').textContent).toMatch(/Choose an outcome/);
    fireEvent.change(within(sf).getByLabelText('Outcome'), { target: { value: 'ward' } });
    fireEvent.click(within(sf).getByRole('button', { name: 'Confirm' }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/409.*final state/);
    const last = reqs.filter((r) => r.path.endsWith('/transition')).pop()!;
    expect(last.body).toEqual({ to: 'transferred', outcome: 'ward' });
    expect(last.headers['If-Match']).toBe('4');
  });

  it('a read-only role has no write controls, a 403 on load is readable, and the forms tab lists the form kinds', async () => {
    installMockApi({ theatre: true }, routes({ [`GET ${TH}/cases`]: () => problem(403, 'role not permitted (synthetic)') }));
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="admin" />);
    expect((await screen.findAllByRole('alert'))[0].textContent).toMatch(/403.*role not permitted/);
    expect(screen.getByText(/Read-only/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New record' })).toBeNull();
    fireEvent.click(screen.getByRole('tab', { name: 'Forms' }));
    expect(await screen.findByLabelText('Filter by form kind')).toBeInTheDocument();
  });
});

describe('blood bank (unit register, facility-level logs)', () => {
  const BB = '/api/v1/diagnostics/blood-bank';
  it('unit register: reference (unit number) is required; a facility log without a patient sends facilityId; a duplicate unit is a readable 409', async () => {
    let n = 0;
    const reqs = installMockApi({ blood_bank: true }, {
      [`GET ${BB}/units`]: () => page([]), [`GET ${BB}/form-records`]: () => page([]),
      [`POST ${BB}/units`]: () => (++n === 1 ? problem(409, 'a record with this reference already exists') : { status: 201, body: { ...rec({ id: 'u1', kind: 'blood_unit', patientId: null, reference: 'U-100', status: null }) } }),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('blood_bank')!} role="admin" />);
    expect(await screen.findByRole('tab', { name: 'Blood unit register' })).toBeInTheDocument();
    fireEvent.click(await screen.findByRole('button', { name: 'New record' }));
    let form = screen.getByTestId('clin-form');
    fireEvent.change(within(form).getByLabelText('Facility ID (log without a patient)'), { target: { value: 'fac-1' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);
    fireEvent.change(within(form).getByLabelText('Unit number (reference)'), { target: { value: 'U-100' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/409.*already exists/);
    form = screen.getByTestId('clin-form');
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    expect(await screen.findByText('Record created.')).toBeInTheDocument();
    const posts = reqs.filter((r) => r.method === 'POST');
    expect(posts[1].body).toEqual({ kind: 'blood_unit', patientId: null, facilityId: 'fac-1', notes: null, answers: {}, reference: 'U-100' });
    expect(posts[1].headers['Idempotency-Key']).toBe(posts[0].headers['Idempotency-Key']);
    expect(screen.queryByRole('tab', { name: 'Counts' })).toBeNull(); // the contract has no blood-bank report: nothing is computed client-side
  });
});

describe('staged shape (consent)', () => {
  const CR = '/api/v1/patient-access/consent-records';
  const cr = (o: Record<string, unknown> = {}) => ({ id: 'c1', facilityId: 'fac-1', patientId: 'p-1', formType: 'general_consent_to_treat', formVersion: 'v1', stage: 'explained', answers: {}, notes: null, signatories: [], createdBy: 'u', createdAt: '2026-11-14T08:00:00Z', updatedAt: '2026-11-14T08:00:00Z', version: 2, ...o });
  it('signing needs at least one named signatory; a signed record is locked and can be withdrawn with a reason; summary counts come from the server', async () => {
    let cur = cr();
    const reqs = installMockApi({ consent: true }, {
      [`GET ${CR}/summary`]: () => ({ status: 200, body: { counts: [{ formType: 'general_consent_to_treat', stage: 'signed', count: 4 }] } }),
      [`GET ${CR}`]: () => page([cur]),
      [`POST ${CR}/c1/advance`]: (r: Req) => { cur = cr({ stage: 'signed', signedAt: '2026-11-14T09:00:00Z', signedBy: 'u', signatories: r.body.signatories, version: 3 }); return { status: 200, body: cur }; },
      [`POST ${CR}/c1/withdraw`]: (r: Req) => { cur = cr({ stage: 'signed', signedAt: '2026-11-14T09:00:00Z', withdrawnAt: '2026-11-14T10:00:00Z', version: 4 }); return { status: 200, body: cur }; },
    });
    render(<ClinicalFormsScreen def={getClinicalModule('consent')!} role="admin" />);
    fireEvent.click(await screen.findByRole('button', { name: /Move to Signed/ }));
    const sf = screen.getByTestId('clin-step-form');
    fireEvent.click(within(sf).getByRole('button', { name: 'Confirm' }));
    expect(within(sf).getByRole('alert').textContent).toMatch(/at least one signatory/);
    expect(reqs.filter((r) => r.method === 'POST')).toHaveLength(0);
    fireEvent.change(within(sf).getByLabelText('Signatory role'), { target: { value: 'guardian' } });
    fireEvent.change(within(sf).getByLabelText('Signatory name'), { target: { value: 'Synthetic Guardian' } });
    fireEvent.click(within(sf).getByRole('button', { name: 'Confirm' }));
    await screen.findByText('Moved to Signed.');
    const adv = reqs.find((r) => r.path.endsWith('/advance'))!;
    expect(adv.body).toEqual({ toStage: 'signed', signatories: [{ role: 'guardian', name: 'Synthetic Guardian' }] });
    expect(adv.headers['If-Match']).toBe('2');
    expect(screen.queryByRole('button', { name: /^Edit/ })).toBeNull(); // signed: the server would answer 409
    fireEvent.click(screen.getByRole('button', { name: /^Withdraw/ }));
    fireEvent.change(within(screen.getByTestId('clin-withdraw-form')).getByLabelText('Reason (optional)'), { target: { value: 'synthetic reason' } });
    fireEvent.click(within(screen.getByTestId('clin-withdraw-form')).getByRole('button', { name: 'Confirm withdrawal' }));
    await screen.findByText(/Record withdrawn/);
    expect(reqs.find((r) => r.path.endsWith('/withdraw'))!.body).toEqual({ reason: 'synthetic reason' });
    expect(screen.getByText('Withdrawn')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Withdraw/ })).toBeNull();
    fireEvent.click(screen.getByRole('tab', { name: 'Counts' }));
    expect(await screen.findByTestId('clin-count-row')).toHaveTextContent('4');
  });

  it('a 409 on advance (stage conflict) is shown with the server reason', async () => {
    installMockApi({ consent: true }, {
      [`GET ${CR}`]: () => page([cr({ stage: 'shown' })]),
      [`POST ${CR}/c1/advance`]: () => problem(409, 'next stage from shown is explained'),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('consent')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('button', { name: /Move to Explained/ }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/409.*next stage from shown is explained/);
  });
});

describe('pathology (read-only admin, clinician write)', () => {
  const PR = '/api/v1/diagnostics/pathology-records';
  it('admin reads but sees no New record / Edit / Move buttons (the server would answer 403)', async () => {
    installMockApi({ anatomic_pathology: true }, {
      [`GET ${PR}/summary`]: () => ({ status: 200, body: { counts: [] } }),
      [`GET ${PR}`]: () => page([{ id: 'a1', patientId: 'p-1', facilityId: 'fac-1', formType: 'grossing_worksheet', stage: 'grossing', answers: {}, signatories: [], createdBy: 'u', createdAt: '2026-11-14T08:00:00Z', updatedAt: '2026-11-14T08:00:00Z', version: 1 }]),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('anatomic_pathology')!} role="admin" />);
    expect(await screen.findByText('Grossing')).toBeInTheDocument();
    expect(screen.getByText(/Read-only/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New record' })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Edit/ })).toBeNull();
    expect(screen.queryByRole('button', { name: /Move to/ })).toBeNull();
  });
});

describe('specialty shape (oncology, dental, cardiology)', () => {
  const ON = '/api/v1/specialties/oncology';
  const onRec = (o: Record<string, unknown> = {}) => ({ id: 'o1', facilityId: 'fac-1', patientId: 'p-1', formType: 'tnm_staging', notes: 'n', answers: { t: 'x' }, regimenId: null, recordedBy: 'u', recordedAt: '2026-11-14T08:00:00Z', updatedBy: 'u', updatedAt: '2026-11-14T08:00:00Z', version: 7, ...o });

  it('create sends formType + regimenId from the clinic catalogue; the spill checklist can be a facility log; edit sends If-Match', async () => {
    const reqs = installMockApi({ oncology: true }, {
      [`GET ${ON}/records`]: () => page([onRec()]),
      [`GET ${ON}/regimens`]: () => page([{ id: 'rg-1', name: 'Synthetic regimen', description: null, active: true, version: 1 }, { id: 'rg-2', name: 'Retired regimen', description: null, active: false, version: 1 }]),
      [`POST ${ON}/records`]: () => ({ status: 201, body: onRec({ id: 'o2', formType: 'chemotherapy_spill_cleanup_checklist', patientId: null, regimenId: 'rg-1', version: 1 }) }),
      [`PUT ${ON}/records/o1`]: () => ({ status: 200, body: onRec({ version: 8 }) }),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('oncology')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('button', { name: 'New record' }));
    const form = screen.getByTestId('clin-form');
    fireEvent.change(within(form).getByLabelText('Form kind'), { target: { value: 'chemotherapy_spill_cleanup_checklist' } });
    await within(form).findByRole('option', { name: 'Synthetic regimen' }); // wait for the regimen catalogue (CI race)
    expect(within(form).queryByText('Retired regimen')).toBeNull();
    fireEvent.change(within(form).getByLabelText('Regimen (from the clinic catalogue)'), { target: { value: 'rg-1' } });
    fireEvent.change(within(form).getByLabelText('Facility ID (log without a patient)'), { target: { value: 'fac-1' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    await screen.findByText('Record created.');
    const post = reqs.find((r) => r.method === 'POST')!;
    expect(post.body).toEqual({ formType: 'chemotherapy_spill_cleanup_checklist', patientId: null, facilityId: 'fac-1', notes: null, answers: {}, regimenId: 'rg-1' });
    fireEvent.click(screen.getAllByRole('button', { name: /^Edit/ })[1]);
    fireEvent.click(within(screen.getByTestId('clin-form')).getByRole('button', { name: 'Save changes' }));
    await screen.findByText('Record saved.');
    const put = reqs.find((r) => r.method === 'PUT')!;
    expect(put.headers['If-Match']).toBe('7');
    expect(put.body).toEqual({ notes: 'n', answers: { t: 'x' }, regimenId: null });
  });

  it('activity report: inclusive dates sent as date, counts and distinct patients are the server\'s; a bad range is stopped locally', async () => {
    const reqs = installMockApi({ ent: true }, {
      ['GET /api/v1/specialties/ent/records']: () => page([]),
      ['GET /api/v1/specialties/ent/reports/activity']: () => ({ status: 200, body: { from: '2026-11-01', to: '2026-11-10', byFormType: [{ formType: 'hearing_aid_fitting', count: 5 }], distinctPatients: 3 } }),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('ent')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Counts' }));
    const [from, to] = Array.from(document.querySelectorAll('input[type="date"]')) as HTMLInputElement[];
    fireEvent.change(from, { target: { value: '2026-11-10' } });
    fireEvent.change(to, { target: { value: '2026-11-01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Run report' }));
    expect(screen.getByRole('alert').textContent).toMatch(/start date/);
    fireEvent.change(from, { target: { value: '2026-11-01' } });
    fireEvent.change(to, { target: { value: '2026-11-10' } });
    fireEvent.click(screen.getByRole('button', { name: 'Run report' }));
    expect(await screen.findByTestId('clin-count-row')).toHaveTextContent('5');
    expect(screen.getByTestId('clin-distinct')).toHaveTextContent('3');
    expect(reqs.find((r) => r.path.includes('/reports/activity'))!.url).toContain('from=2026-11-01&to=2026-11-10');
  });

  it('record-counts report sends a half-open date-time range [from, to + 1 day)', async () => {
    const reqs = installMockApi({ cardiology: true }, {
      ['GET /api/v1/specialties/cardiology/records']: () => page([]),
      ['GET /api/v1/specialties/cardiology/reports/record-counts']: () => ({ status: 200, body: { from: 'x', to: 'y', items: [{ formType: 'anticoagulation_inr_monitoring', count: 2 }] } }),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('cardiology')!} role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Counts' }));
    const [from, to] = Array.from(document.querySelectorAll('input[type="date"]')) as HTMLInputElement[];
    fireEvent.change(from, { target: { value: '2026-11-01' } });
    fireEvent.change(to, { target: { value: '2026-11-30' } });
    fireEvent.click(screen.getByRole('button', { name: 'Run report' }));
    await screen.findByTestId('clin-count-row');
    const u = decodeURIComponent(reqs.find((r) => r.path.includes('/reports/record-counts'))!.url);
    expect(u).toContain('from=2026-11-01T00:00:00Z');
    expect(u).toContain('to=2026-12-01T00:00:00Z');
  });

  it('oncology regimen catalogue: empty by default with the notice; admin adds (Idempotency-Key, If-Match on edit); clinician is read-only', async () => {
    const list: any[] = [];
    const reqs = installMockApi({ oncology: true }, {
      [`GET ${ON}/records`]: () => page([]),
      [`GET ${ON}/regimens`]: () => page([...list]),
      [`POST ${ON}/regimens`]: (r: Req) => { const x = { id: 'rg-9', name: r.body.name, description: r.body.description, active: r.body.active, version: 1 }; list.push(x); return { status: 201, body: x }; },
      [`PUT ${ON}/regimens/rg-9`]: (r: Req) => ({ status: 200, body: { id: 'rg-9', ...r.body, version: 2 } }),
    });
    const { unmount } = render(<ClinicalFormsScreen def={getClinicalModule('oncology')!} role="admin" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Regimen catalogue' }));
    expect(await screen.findByText('No regimens defined yet.')).toBeInTheDocument();
    expect(screen.getByText(/no dose, cycle or body-surface figure is computed/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Add regimen' }));
    fireEvent.change(screen.getByLabelText('Regimen name'), { target: { value: 'Synthetic regimen' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save regimen' }));
    expect(await screen.findByText('Synthetic regimen')).toBeInTheDocument();
    expect(reqs.find((r) => r.method === 'POST' && r.path.endsWith('/regimens'))!.headers['Idempotency-Key']).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Edit Synthetic regimen' }));
    fireEvent.change(screen.getByLabelText('Description'), { target: { value: 'synthetic text' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save regimen' }));
    await waitFor(() => expect(reqs.some((r) => r.method === 'PUT')).toBe(true));
    expect(reqs.find((r) => r.method === 'PUT')!.headers['If-Match']).toBe('1');
    unmount();
    render(<ClinicalFormsScreen def={getClinicalModule('oncology')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('tab', { name: 'Regimen catalogue' }));
    expect(await screen.findByText(/only an administrator can change the regimen catalogue/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add regimen' })).toBeNull();
  });

  it('behavioural health: with patient search OFF the ID is typed; a 403 on create is shown readably', async () => {
    const reqs = installMockApi({ behavioural_health: true }, {
      ['GET /api/v1/specialties/behavioural-health/records']: () => page([]),
      ['POST /api/v1/specialties/behavioural-health/records']: () => problem(403, 'role not permitted'),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('behavioural_health')!} role="clinician" />);
    fireEvent.click(await screen.findByRole('button', { name: 'New record' }));
    const form = screen.getByTestId('clin-form');
    fireEvent.change(within(form).getByLabelText('Form kind'), { target: { value: 'safety_plan' } });
    fireEvent.change(within(form).getByLabelText(/Patient ID/), { target: { value: 'p-77' } });
    fireEvent.click(within(form).getByRole('button', { name: 'Use this patient' }));
    fireEvent.click(within(form).getByRole('button', { name: 'Create record' }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/403.*role not permitted/);
    expect(reqs.find((r) => r.method === 'POST')!.body.patientId).toBe('p-77');
    expect(reqs.filter((r) => r.path.startsWith('/api/v1/patient-access'))).toHaveLength(0);
  });
});

describe('clinician inbox', () => {
  const IN = '/api/v1/outpatient-clinical/clinician-inbox-tasks';
  const task = (o: Record<string, unknown> = {}) => ({ id: 't1', facilityId: 'fac-1', taskType: 'result_sign_off', priority: 'high', patientId: 'p-1', assignedClinician: 'Synthetic Doctor', summaryEn: 'Sign the synthetic result', summaryFr: 'Signer le résultat synthétique', status: 'pending', createdBy: 'u', createdAt: '2026-11-14T08:00:00Z', updatedAt: '2026-11-14T08:00:00Z', version: 1, ...o });
  it('lists tasks in the UI language; sign sends If-Match with no body; a 409 (already signed) is shown; create needs both summaries', async () => {
    let n = 0;
    const reqs = installMockApi({ clinician_inbox: true }, {
      [`GET ${IN}/summary`]: () => ({ status: 200, body: { counts: [{ taskType: 'result_sign_off', status: 'pending', count: 2 }] } }),
      [`GET ${IN}`]: () => page([task()]),
      [`POST ${IN}/t1/sign`]: () => (++n === 1 ? problem(409, 'task is already signed') : { status: 200, body: task({ status: 'signed', version: 2 }) }),
      [`POST ${IN}`]: () => ({ status: 201, body: task({ id: 't2', summaryEn: 'New synthetic task' }) }),
    });
    const { unmount } = render(<ClinicalFormsScreen def={getClinicalModule('clinician_inbox')!} role="clinician" language="fr" />);
    expect(await screen.findByText('Signer le résultat synthétique')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /^Signer/ }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/409.*already signed/);
    fireEvent.click(screen.getByRole('button', { name: /^Signer/ }));
    await waitFor(() => expect(screen.queryByRole('button', { name: /^Signer:/ })).toBeNull());
    const signs = reqs.filter((r) => r.path.endsWith('/sign'));
    expect(signs[0].headers['If-Match']).toBe('1');
    expect(signs[0].body).toBeUndefined();
    unmount();
    render(<ClinicalFormsScreen def={getClinicalModule('clinician_inbox')!} role="admin" />);
    fireEvent.click(await screen.findByRole('button', { name: 'New record' }));
    expect(screen.queryByRole('button', { name: /^Sign/ })).toBeNull(); // admin may create but not sign
    fireEvent.click(within(screen.getByTestId('clin-form')).getByRole('button', { name: 'Create record' }));
    expect(await screen.findByText(/Choose a patient first/)).toBeInTheDocument();
  });
});

describe('French labels and no offline fallback', () => {
  it('French UI: title, tabs, buttons and a French refusal sentence', async () => {
    installMockApi({ theatre: true }, {
      [`GET ${TH}/cases`]: () => page([rec()]),
      [`PUT ${TH}/cases/th-1`]: () => problem(412, 'version mismatch'),
    });
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" language="fr" />);
    expect(await screen.findByRole('heading', { name: 'Bloc opératoire, anesthésie et chirurgie' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Interventions au bloc' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Nouvel enregistrement' })).toBeInTheDocument();
    fireEvent.click(await screen.findByRole('button', { name: /^Modifier/ }));
    fireEvent.click(within(screen.getByTestId('clin-form')).getByRole('button', { name: 'Enregistrer les modifications' }));
    expect((await screen.findByTestId('clin-error')).textContent).toMatch(/modifié par quelqu’un d’autre/);
    expect(document.querySelector('section')!.getAttribute('lang')).toBe('fr');
  });
  it('a network failure on load is shown and nothing is read from or written to offline storage', async () => {
    installMockApi({ theatre: true }, { [`GET ${TH}/cases`]: () => { throw new TypeError('Failed to fetch'); } });
    render(<ClinicalFormsScreen def={getClinicalModule('theatre')!} role="clinician" />);
    expect((await screen.findAllByRole('alert'))[0].textContent).toMatch(/cannot be reached/);
    expect(screen.getByText(/Nothing is stored offline/)).toBeInTheDocument();
  });
});
