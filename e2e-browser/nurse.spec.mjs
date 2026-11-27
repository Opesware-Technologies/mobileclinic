/**
 * Nurse (`triage_nurse`) shift, end to end in the browser: run with `npm run e2e:browser`. Not part of `npx vitest run`.
 * Covers the fixes of docs/audits/NURSE_ACCOUNT_AUDIT.md: nurse menu, triage through the nursing route with NEWS2, triage desk "Start triage",
 * ward rounds with NEWS2 and bed transfer, medication rounds with safety check and witness, shift handover, notifications, my shifts,
 * one data source on the dashboard and the phone layout. Synthetic data only; in-process mock of the typed API; no sleeps.
 */
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { APP, startServer, stopServer, mockApi, scenario, nav } from './harness.mjs';

before(startServer);
after(stopServer);

const OP = '/api/v1/outpatient-clinical';
const PA = '/api/v1/patient-access';
const HO = '/api/v1/hospital-operations';
const IP = '/api/v1/inpatient-acute';
const EM = '/api/v1/orders-medication/emar';
const WF = '/api/v1/workforce';
const NOW = () => new Date().toISOString();
const inMinutes = (m) => new Date(Date.now() + m * 60_000).toISOString();
const page1 = (items) => ({ status: 200, body: { items, nextCursor: null } });

const patient = (id, clinicNumber, fullName, age = 40) => ({
  id, clinicNumber, fullName, registeredAt: '2026-11-01T10:00:00Z', version: 1, facilityId: null,
  age, gender: 'female', phone: '+237 600 000 000', village: 'Synthetic Village', knownAllergies: [], chronicConditions: [],
});
const preconsult = (id, patientId, patientName, extra = {}) => ({
  id, patientId, patientName, clinicNumber: `MC-${id}`, reasonForVisit: 'Synthetic reason', symptoms: [], durationValue: 1, durationUnit: 'days',
  tookPriorMedication: false, painScore: 2, triageAcuity: 'routine', status: 'waiting', createdAt: NOW(), ...extra,
});
const vitalsRow = (preconsultId) => ({ id: `v-${preconsultId}`, preconsultId, recordedAt: NOW(), recordedBy: 'syn-nurse', acuity: 'urgent', vitals: { temperatureC: 38.4 } });

const sidebar = (page) => page.getByRole('navigation', { name: 'Main navigation' });
const navItem = (page, label) => sidebar(page).getByRole('button', { name: label, exact: true });

/** Fills the triage form for the selected patient with vitals that give NEWS2 5 (RR 22 => 2, SpO2 95 => 1, T 38.5 => 1, HR 100 => 1). */
async function fillTriage(page, reason) {
  await page.getByPlaceholder('e.g. High fever, chest tightness, severe body pains, child coughing...').fill(reason);
  await page.getByLabel('For how long have you felt this way?', { exact: true }).fill('2');
  await page.getByLabel(/^Systolic/).fill('120');
  await page.getByLabel(/^Diastolic/).fill('80');
  await page.getByLabel(/^Heart Rate/).fill('100');
  await page.getByLabel(/^Temperature/).fill('38.5');
  await page.getByLabel(/^SpO2/).fill('95');
  await page.getByLabel(/^Respiration/).fill('22');
  await page.getByRole('button', { name: 'A · Alert' }).click();
  await page.getByRole('button', { name: 'Room air' }).click();
}

const valueOf = async (loc) => (await loc.innerText()).trim();

test('nurse, device only (no flags): menu, triage with NEWS2 on the device, queue and dashboard, no API call', async () => {
  const api = mockApi({});
  await scenario('nurse_device_only', api, 'triage_nurse', async (page) => {
    // Lands on her dashboard.
    await page.getByTestId('dash-nurse').waitFor();
    assert.match(new URL(page.url()).pathname, /\/dash-nurse$/);
    for (const label of ['My dashboard', 'Triage and vitals', 'Wards and admissions']) await navItem(page, label).waitFor();
    // Doctor / admission workflows are not in the nurse menu; server-only screens are not listed while their module is off.
    for (const label of ['Clinical intake', 'Admission desk', 'Consultation', 'Patient directory', 'Triage queue', 'Medication rounds', 'Shift handover', 'My shifts and leave']) {
      assert.equal(await navItem(page, label).count(), 0, `${label} must not be in the device-only nurse menu`);
    }
    // The top bar follows the same rule (it used to offer "Triage queue", a dead "not enabled" screen, in device-only mode).
    await page.getByTestId('topbar-primary-nav').waitFor();
    assert.equal(await page.getByTestId('topbar-nav-desk-triage').count(), 0, 'no flag-gated screen in the top bar while its module is off');
    const triagedToday = page.getByTestId('kpi-nurse-encounters').locator('.text-3xl');
    await page.waitForFunction(() => !document.querySelector('[data-testid="kpi-nurse-encounters"] .text-3xl')?.textContent?.includes('…'));
    const before = Number(await valueOf(triagedToday));
    const triagedWidget = page.getByTestId('w-triaged').getByTestId('widget-value');
    const triagedBefore = Number(await valueOf(triagedWidget));

    // A doctor workflow opened by URL is refused.
    await page.goto(`${APP}/intake`);
    await page.getByRole('heading', { name: 'Not authorised' }).waitFor();

    // Triage a walk-in registered on the device.
    await page.goto(`${APP}/triage`);
    await page.getByRole('button', { name: 'Register New Patient' }).first().click();
    await page.getByLabel('Full name').fill('Synthetic Nurse Walkin');
    await page.getByLabel('Age (years)').fill('34');
    await page.getByLabel('Village / community').fill('Synthetic Hamlet');
    await page.getByRole('button', { name: 'Register & continue' }).click();
    await page.getByRole('heading', { name: 'Synthetic Nurse Walkin' }).waitFor();
    await fillTriage(page, 'Synthetic fever and cough');
    await page.getByTestId('news2-score').getByText('5', { exact: true }).waitFor();
    await page.getByTestId('news2-panel').getByText('Medium').waitFor();
    await page.getByRole('button', { name: 'Complete Triage & Send to Doctor' }).click();
    const saved = page.getByRole('status').filter({ hasText: 'Where the patient went' });
    await saved.getByText('Synthetic Nurse Walkin is now waiting for the doctor (consultation queue).').waitFor();
    await page.getByTestId('triage-saved-news2').getByText(/NEWS2 5 · Risk: Medium \(computed on this device\)/).waitFor();
    // In the waiting queue (a nurse re-triages; she never opens the consultation).
    await page.getByRole('button', { name: 'Re-triage: Synthetic Nurse Walkin' }).waitFor();
    assert.equal(await page.getByRole('button', { name: 'Consult', exact: true }).count(), 0);

    // Dashboard reflects it.
    await nav(page, 'My dashboard');
    await page.getByTestId('dash-nurse').waitFor();
    await page.waitForFunction((n) => Number(document.querySelector('[data-testid="kpi-nurse-encounters"] .text-3xl')?.textContent) === n, before + 1);
    assert.equal(Number(await valueOf(triagedWidget)), triagedBefore + 1);

    const other = api.requests.filter((r) => r.path !== '/api/v1/platform/api-flags');
    assert.deepEqual(other.map((r) => `${r.method} ${r.path}`), [], 'device-only mode sends nothing but the flag read');
  });
});

test('nurse, outpatient_clinical + patient_access + hospital_operations: desk check-in, mark done, Start triage, triage on the nursing route, registration', async () => {
  const patients = [patient('srv-n1', 'MC-2001', 'Synthetic Desk Arrival'), patient('srv-n2', 'MC-2002', 'Synthetic Desk Second')];
  const queue = [];
  const desk = [
    { id: 'wi-t1', queue: 'triage', patientId: 'srv-n1', patientName: 'Synthetic Desk Arrival', title: 'Triage', priority: 'urgent', status: 'open', version: 1, createdAt: inMinutes(-25) },
    { id: 'wi-t2', queue: 'triage', patientId: 'srv-n2', patientName: 'Synthetic Desk Second', title: 'Triage', priority: 'routine', status: 'open', version: 1, createdAt: inMinutes(-10) },
  ];
  const api = mockApi({ outpatient_clinical: true, patient_access: true, hospital_operations: true }, {
    [`GET ${PA}/patients`]: () => page1(patients),
    [`POST ${PA}/patients`]: (r) => { const p = patient('srv-new', 'MC-2099', r.body.fullName, r.body.age); patients.push(p); return { status: 201, body: p }; },
    [`GET ${OP}/preconsults`]: () => page1(queue),
    [`POST ${OP}/nursing/preconsults`]: (r) => {
      const pc = preconsult('pc-n1', r.body.patientId, 'Synthetic Desk Arrival', { triageAcuity: 'urgent', reasonForVisit: r.body.reasonForVisit });
      queue.push({ preconsult: pc, latestVitals: vitalsRow('pc-n1') });
      return { status: 201, body: {
        preconsult: pc, score: { score: 6, acuity: 'urgent', label: 'Urgent', triggers: ['Fever'], rationale: 'Synthetic', recommendedAction: 'See soon' },
        alerts: [], alertsEnabled: false, scorePolicyVersion: 0, scorePolicyLabel: 'default', alertsPolicyVersion: 0, alertsPolicyLabel: 'default',
        news2: { status: 'computed', score: 5, riskLevel: 'medium', triggerCode: 'MEDIUM', redParameters: [], responsibleClinicianNotified: false, notice: 'Synthetic' },
      } };
    },
    [`GET ${HO}/queues/triage`]: () => page1(desk.filter((d) => d.status === 'open')),
    [`POST ${HO}/check-ins`]: (r) => {
      const it = { ...desk[0], id: 'wi-t3', patientId: r.body.patientId, patientName: 'Synthetic Checked In', priority: 'routine', createdAt: NOW() };
      desk.push(it);
      return { status: 201, body: it };
    },
    [`POST ${HO}/worklist-items/wi-t2/complete`]: () => { desk[1] = { ...desk[1], status: 'done', version: 2 }; return { status: 200, body: desk[1] }; },
  });
  await scenario('nurse_triage_server', api, 'triage_nurse', async (page) => {
    await nav(page, 'Triage queue');
    await page.getByTestId('desk-triage').getByText('Synthetic Desk Arrival').waitFor();
    assert.equal(await page.getByText('Read-only: your role can view this desk but cannot act on it.').count(), 0, 'the nurse may act on the triage desk');

    // Check in a returning patient.
    await page.getByRole('button', { name: 'Check in a returning patient' }).click();
    await page.getByLabel('Patient ID').fill('srv-n9');
    const checkIn = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${HO}/check-ins`));
    await page.getByRole('button', { name: 'Save', exact: true }).click();
    const ci = await checkIn;
    assert.equal(ci.postDataJSON().patientId, 'srv-n9');
    assert.match(ci.headers()['idempotency-key'] ?? '', /\S{8,}/);
    await page.getByText('Synthetic Checked In').waitFor();

    // Mark a row done.
    const done = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${HO}/worklist-items/wi-t2/complete`));
    await page.getByRole('button', { name: 'Mark done Synthetic Desk Second' }).click();
    await done;
    await page.getByText('Synthetic Desk Second').waitFor({ state: 'detached' });

    // Start triage opens the triage screen with that patient selected.
    await page.getByRole('button', { name: 'Start triage Synthetic Desk Arrival' }).click();
    await page.waitForURL(/\/triage$/);
    await page.getByRole('heading', { name: 'Synthetic Desk Arrival' }).waitFor();
    await fillTriage(page, 'Synthetic headache');
    const sent = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OP}/nursing/preconsults`));
    await page.getByRole('button', { name: 'Complete Triage & Send to Doctor' }).click();
    const t = await sent;
    assert.match(t.headers()['idempotency-key'] ?? '', /\S{8,}/);
    const body = t.postDataJSON();
    assert.equal(body.patientId, 'srv-n1');
    assert.deepEqual(body.observations, { consciousness: 'A', onSupplementalO2: false });
    assert.equal(body.vitals.respiratoryRate, 22);
    assert.equal(body.vitals.spO2Percent, 95);
    assert.equal(api.requests.filter((r) => r.method === 'POST' && r.path === `${OP}/preconsults`).length, 0, 'never the clinician-only route');
    const saved = page.getByRole('status').filter({ hasText: 'Where the patient went' });
    await saved.getByText(/Synthetic Desk Arrival is now waiting for the doctor/).waitFor();
    await saved.getByText('Priority set by the server').waitFor();
    await saved.getByText('Urgent', { exact: true }).waitFor();
    await page.getByTestId('triage-saved-news2').getByText('NEWS2 5 · Risk: Medium (computed by the server)').waitFor();
    // The waiting queue is re-read from the server.
    await page.getByRole('button', { name: 'Re-triage: Synthetic Desk Arrival' }).waitFor();

    // Register a walk-in on the server, then they are selected for triage.
    await page.getByRole('button', { name: 'Register New Patient' }).first().click();
    await page.getByLabel('Full name').fill('Synthetic Server Walkin');
    await page.getByLabel('Age (years)').fill('29');
    await page.getByLabel('Village / community').fill('Synthetic Hamlet');
    const reg = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${PA}/patients`));
    await page.getByRole('button', { name: 'Register & continue' }).click();
    const rq = await reg;
    assert.equal(rq.postDataJSON().fullName, 'Synthetic Server Walkin');
    assert.match(rq.headers()['idempotency-key'] ?? '', /\S{8,}/);
    await page.getByRole('heading', { name: 'Synthetic Server Walkin' }).waitFor();
  });
});

// ---------- wards ----------
const ward = { id: 'w-n', name: 'Synthetic Medical Ward', category: 'general', capacity: 3, version: 1 };
const wardBeds = () => [
  { id: 'b-1', wardId: 'w-n', label: 'N-BED-1', status: 'available', version: 1 },
  { id: 'b-2', wardId: 'w-n', label: 'N-BED-2', status: 'occupied', currentAdmissionId: 'adm-n1', version: 4 },
  { id: 'b-3', wardId: 'w-n', label: 'N-BED-3', status: 'cleaning', version: 2 },
];
const admission = { id: 'adm-n1', patientId: 'srv-a1', patientName: 'Synthetic Inpatient Amina', wardId: 'w-n', bedId: 'b-2', admittedAt: '2026-11-25T08:00:00Z',
  admittedBy: 'Dr Synthetic', provisionalDiagnosis: 'Synthetic pneumonia', status: 'admitted', version: 3 };

test('nurse, inpatient_acute: ward board from the server, empty round form, NEWS2 escalation, nursing note POST, Transfer only (no Admit/Discharge/Mark clean), transfer with If-Match', async () => {
  const beds = wardBeds();
  const admissions = [{ ...admission }];
  const notes = [];
  const api = mockApi({ inpatient_acute: true, patient_access: true }, {
    [`GET ${PA}/patients`]: () => page1([patient('srv-a1', 'MC-3001', 'Synthetic Inpatient Amina', 52)]),
    [`GET ${IP}/wards`]: () => page1([ward]),
    [`GET ${IP}/beds`]: () => page1(beds),
    [`GET ${IP}/admissions`]: () => page1(admissions),
    [`GET ${IP}/admissions/adm-n1/nursing-notes`]: () => page1(notes),
    [`POST ${IP}/admissions/adm-n1/nursing-notes`]: (r) => {
      const n = { id: `note-${notes.length + 1}`, admissionId: 'adm-n1', nurseName: r.body.nurseName ?? '', vitals: r.body.vitals, observation: r.body.observation, interventions: r.body.interventions ?? '', notedAt: NOW() };
      notes.unshift(n);
      return { status: 201, body: n };
    },
    [`POST ${IP}/news2/evaluations`]: () => ({ status: 200, body: {
      score: 12, riskLevel: 'high', sepsisScreeningRequired: true, singleParameterRed: true, redParameters: ['respiratoryRate', 'spo2'],
      parameterScores: { respiratoryRate: 3, spo2: 3 }, triggerCode: 'HIGH', responseConfigured: false, response: null, notice: 'Synthetic', policyVersion: 1, policyLabel: 'RCP 2017',
    } }),
    [`GET ${IP}/admissions/adm-n1/transfers`]: () => ({ status: 200, body: { items: [] } }),
    [`POST ${IP}/admissions/adm-n1/transfer`]: (r) => {
      admissions[0] = { ...admissions[0], bedId: r.body.toBedId, version: 4 };
      beds[0] = { ...beds[0], status: 'occupied', currentAdmissionId: 'adm-n1' };
      beds[1] = { ...beds[1], status: 'cleaning', currentAdmissionId: null };
      return { status: 200, body: admissions[0] };
    },
    [`GET ${IP}/nursing/form-records`]: () => page1([]),
  });
  await scenario('nurse_ward_round', api, 'triage_nurse', async (page) => {
    await nav(page, 'Wards and admissions');
    const card = page.getByTestId('bed-b-2');
    await card.getByText('Synthetic Inpatient Amina').waitFor();
    // Only the actions the server allows a nurse.
    for (const name of ['Admit patient', 'Admit', 'Discharge', 'Mark clean', 'Open admission form', 'Consult']) {
      assert.equal(await page.getByRole('button', { name, exact: true }).count(), 0, `${name} must not be offered to a nurse`);
    }
    await card.getByRole('button', { name: 'Transfer bed' }).waitFor();

    await card.getByRole('button', { name: 'Rounds', exact: true }).click();
    const dlg = page.getByTestId('rounds-dialog');
    await dlg.waitFor();
    // Nothing pre-filled: every observation starts empty.
    for (const label of [/^Respiratory rate/, /^SpO2/, /^Systolic/, /^Diastolic/, /^Heart rate/, /^Temperature/, /^Pain score/]) {
      assert.equal(await dlg.getByLabel(label).inputValue(), '', `${label} must start empty`);
    }
    assert.equal(await dlg.getByLabel(/^Supplemental oxygen/).inputValue(), '');
    assert.equal(await dlg.getByLabel(/^Consciousness/).inputValue(), '');
    // Abnormal observations: the device NEWS2 escalates before saving.
    await dlg.getByLabel(/^Respiratory rate/).fill('26');
    await dlg.getByLabel(/^SpO2/).fill('90');
    await dlg.getByLabel(/^Systolic/).fill('95');
    await dlg.getByLabel(/^Heart rate/).fill('125');
    await dlg.getByLabel(/^Temperature/).fill('39.5');
    await dlg.getByLabel(/^Supplemental oxygen/).selectOption('no');
    await dlg.getByLabel(/^Consciousness/).selectOption('A');
    const banner = dlg.getByTestId('news2-banner');
    await banner.getByText(/NEWS2 12 · EMERGENCY RESPONSE/).waitFor();
    assert.equal(await banner.getAttribute('role'), 'alert');
    await dlg.getByLabel(/^Observation/).fill('Synthetic: breathless, febrile');
    const note = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${IP}/admissions/adm-n1/nursing-notes`));
    await dlg.getByRole('button', { name: 'Save nursing round' }).click();
    const n = (await note).postDataJSON();
    assert.equal(n.vitals.respiratoryRate, 26);
    assert.equal(n.vitals.spO2Percent, 90);
    assert.equal(n.vitals.avpu, 'A');
    assert.equal(n.vitals.onSupplementalO2, false);
    assert.equal(n.vitals.news2Score, 12);
    assert.equal(n.vitals.news2Source, 'server');
    assert.ok(n.nurseName && !/Beatrice|Fatima|Kwame/.test(n.nurseName), 'author is the signed-in user, never a fixed demo name');
    assert.equal(api.requests.filter((r) => r.path === `${IP}/news2/evaluations`).length, 1);
    await banner.getByText(/calculated by the server/).waitFor();
    await dlg.getByText('Screen for sepsis.').waitFor();
    await dlg.getByText('Synthetic: breathless, febrile').waitFor();
    await dlg.getByRole('button', { name: 'Close' }).first().click();
    await dlg.waitFor({ state: 'detached' });

    // Bed transfer: same admission, new bed, If-Match = admission version, Idempotency-Key.
    await card.getByRole('button', { name: 'Transfer bed' }).click();
    const tdlg = page.getByTestId('transfer-dialog');
    await tdlg.getByLabel(/^New bed/).selectOption('b-1');
    await tdlg.getByLabel(/^Reason/).fill('Synthetic: closer to the nursing station');
    const tr = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${IP}/admissions/adm-n1/transfer`));
    await tdlg.getByRole('button', { name: 'Confirm transfer' }).click();
    const t = await tr;
    assert.equal(t.headers()['if-match'], '3');
    assert.match(t.headers()['idempotency-key'] ?? '', /\S{8,}/);
    assert.deepEqual(t.postDataJSON(), { toBedId: 'b-1', reason: 'Synthetic: closer to the nursing station' });
    await page.getByTestId('bed-b-1').getByText('Synthetic Inpatient Amina').waitFor();
    assert.equal(api.requests.filter((r) => r.method === 'POST' && (r.path === `${IP}/admissions` || r.path.endsWith('/discharge') || r.path.endsWith('/clean'))).length, 0);
  });
});

// ---------- medication rounds ----------
test('nurse, emar + inpatient_acute (French): doses with patient names, safety check then administer, high-alert witness token, not-given with a translated reason', async () => {
  const tasks = [
    { id: 't-1', orderId: 'o-para', patientId: 'srv-a1', scheduledAt: inMinutes(-5), status: 'scheduled' },
    { id: 't-2', orderId: 'o-ins', patientId: 'srv-a1', scheduledAt: inMinutes(10), status: 'scheduled' },
    { id: 't-3', orderId: 'o-para', patientId: 'srv-b2', scheduledAt: inMinutes(15), status: 'scheduled' },
  ];
  const orders = [
    { id: 'o-para', patientId: 'srv-a1', drugCode: 'SYN-PARA', drugName: 'Synthetic paracetamol', doseValue: 1, doseUnit: 'g', route: 'PO' },
    { id: 'o-ins', patientId: 'srv-a1', drugCode: 'SYN-INS', drugName: 'Synthetic insulin', drugClass: 'insulin', doseValue: 6, doseUnit: 'IU', route: 'SC' },
  ];
  const admissions = [{ ...admission }, { ...admission, id: 'adm-n2', patientId: 'srv-b2', patientName: 'Synthetic Inpatient Bello', bedId: 'b-1', version: 1 }];
  const beds = wardBeds(); beds[0] = { ...beds[0], status: 'occupied', currentAdmissionId: 'adm-n2' };
  const settle = (id, patch) => { const i = tasks.findIndex((x) => x.id === id); tasks[i] = { ...tasks[i], ...patch }; return tasks[i]; };
  const api = mockApi({ emar: true, inpatient_acute: true }, {
    [`GET ${IP}/wards`]: () => page1([ward]),
    [`GET ${IP}/beds`]: () => page1(beds),
    [`GET ${IP}/admissions`]: () => page1(admissions),
    // The eMAR lists are plain arrays on the server (see createEmarApi).
    [`GET ${EM}/administrations`]: (r) => ({ status: 200, body: tasks.filter((x) => (!r.query.get('status') || x.status === r.query.get('status')) && (!r.query.get('patientId') || x.patientId === r.query.get('patientId'))) }),
    [`GET ${EM}/orders`]: () => ({ status: 200, body: orders }),
    [`GET ${EM}/config`]: () => ({ status: 200, body: { version: 1, windowMinutes: 60, timeCriticalWindowMinutes: 30, configured: true } }),
    [`GET ${EM}/administrations/t-1/safety-check`]: () => ({ status: 200, body: { taskId: 't-1', patientId: 'srv-a1', highAlert: false, allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true } }),
    [`GET ${EM}/administrations/t-2/safety-check`]: () => ({ status: 200, body: { taskId: 't-2', patientId: 'srv-a1', highAlert: true, highAlertLabel: 'Insuline', allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true } }),
    [`GET ${EM}/administrations/t-3/safety-check`]: () => ({ status: 200, body: { taskId: 't-3', patientId: 'srv-b2', highAlert: false, allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true } }),
    [`POST ${EM}/administrations/t-2/witness`]: (r) => ({ status: 201, body: { witnessToken: 'wt-synthetic-1', witnessUserId: r.body.witnessUserId, expiresAt: inMinutes(5) } }),
    [`POST ${EM}/administrations/`]: (r) => {
      const [, id, action] = r.path.match(/administrations\/([^/]+)\/([^/]+)$/) ?? [];
      if (action === 'administer') return { status: 201, body: settle(id, { status: 'given', administeredAt: NOW(), administeredBy: 'syn-nurse', withinWindow: true }) };
      if (action === 'not-given') return { status: 201, body: settle(id, { status: r.body.reasonCode === 'patient_refused' ? 'refused' : 'held', reasonCode: r.body.reasonCode, reasonNote: r.body.note ?? null }) };
      return { status: 404, body: { title: 'Not Found', status: 404 } };
    },
  });
  await scenario('nurse_medication_rounds', api, 'triage_nurse', async (page) => {
    await page.getByRole('combobox', { name: 'Language' }).selectOption('fr');
    await nav(page, 'Tournée des médicaments');
    const screen = page.getByTestId('medication-rounds');
    await screen.getByRole('heading', { name: 'Tournée des médicaments' }).waitFor();
    const row1 = screen.getByTestId('dose-t-1');
    await row1.getByText('Synthetic Inpatient Amina', { exact: true }).waitFor();
    await row1.getByText(/Synthetic Medical Ward · Lit N-BED-2/).waitFor();
    assert.equal(await screen.locator('table').getByText('srv-a1', { exact: true }).count(), 0, 'patients are shown by name, never by id');
    // A nurse records doses; she does not prescribe.
    assert.equal(await screen.getByText(/Nouvelle prescription|New medication order/).count(), 0);

    // Ordinary dose: safety check, then administer.
    const safety1 = page.waitForRequest((q) => q.method() === 'GET' && q.url().endsWith(`${EM}/administrations/t-1/safety-check`));
    await row1.getByRole('button', { name: /Administrer ou consigner/ }).click();
    await safety1;
    const dose = page.getByTestId('dose-dialog');
    await dose.getByText('Contrôle de sécurité réussi').waitFor();
    await dose.getByLabel('Code du bracelet (scan)').fill('WB-SYN-1');
    await dose.getByRole('checkbox').check();
    await dose.getByLabel('Code-barres du médicament (scan)').fill('BC-SYN-PARA');
    const give1 = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${EM}/administrations/t-1/administer`));
    await dose.getByRole('button', { name: 'Enregistrer comme administré' }).click();
    const g1 = await give1;
    const b1 = g1.postDataJSON();
    assert.match(g1.headers()['idempotency-key'] ?? '', /\S{8,}/);
    assert.equal(b1.identificationMethod, 'wristband_scan');
    assert.equal(b1.wristbandCode, 'WB-SYN-1');
    assert.equal(b1.productBarcode, 'BC-SYN-PARA');
    assert.equal(b1.witnessToken, null);
    assert.ok(!('secondCheckerId' in b1));
    await screen.getByRole('status').getByText(/Dose enregistrée comme administrée : Synthetic paracetamol pour Synthetic Inpatient Amina/).waitFor();
    // Read the mock's log only once the response is shown: the request event fires before the route handler records the request.
    const s1 = api.requests.findIndex((r) => r.path.endsWith('/t-1/safety-check'));
    const a1 = api.requests.findIndex((r) => r.path.endsWith('/t-1/administer'));
    assert.ok(s1 >= 0 && s1 < a1, 'safety check before administer');

    // High-alert dose: the witness step is required and its token goes in the administer body.
    await screen.getByTestId('dose-t-2').getByRole('button', { name: /Administrer ou consigner/ }).click();
    await dose.getByText(/Médicament à haut risque/).waitFor();
    await dose.getByLabel('Code du bracelet (scan)').fill('WB-SYN-1');
    await dose.getByRole('checkbox').check();
    await dose.getByLabel('Code-barres du médicament (scan)').fill('BC-SYN-INS');
    await dose.getByTestId('missing-step').getByText(/un second infirmier ou médecin doit attester/).waitFor();
    assert.equal(await dose.getByRole('button', { name: 'Enregistrer comme administré' }).isDisabled(), true, 'no high-alert dose without a witness');
    await dose.getByLabel('Identifiant du témoin').fill('syn-nurse-2');
    await dose.getByLabel('Code PIN du témoin').fill('246810');
    const wit = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${EM}/administrations/t-2/witness`));
    await dose.getByRole('button', { name: 'Confirmer le témoin' }).click();
    assert.deepEqual((await wit).postDataJSON(), { witnessUserId: 'syn-nurse-2', pin: '246810' });
    await dose.getByText('Attesté par syn-nurse-2').waitFor();
    const give2 = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${EM}/administrations/t-2/administer`));
    await dose.getByRole('button', { name: 'Enregistrer comme administré' }).click();
    const b2 = (await give2).postDataJSON();
    assert.equal(b2.witnessToken, 'wt-synthetic-1');
    assert.ok(!('secondCheckerId' in b2), 'the deprecated free-text checker is never sent');
    const stored = await page.evaluate(() => JSON.stringify({ ...localStorage }) + JSON.stringify({ ...sessionStorage }));
    assert.ok(!stored.includes('246810'), 'the witness PIN is never stored in the browser');

    // Not given, with a translated reason.
    const row3 = screen.getByTestId('dose-t-3');
    await row3.getByText('Synthetic Inpatient Bello', { exact: true }).waitFor();
    await row3.getByRole('button', { name: /Administrer ou consigner/ }).click();
    await dose.getByRole('tab', { name: 'Non administré', exact: true }).click();
    const reason = dose.getByLabel(/^Motif de non-administration/);
    assert.ok((await reason.locator('option').allInnerTexts()).includes('Refus du patient'));
    await reason.selectOption({ label: 'Refus du patient' });
    const ng = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${EM}/administrations/t-3/not-given`));
    await dose.getByRole('button', { name: 'Enregistrer comme non administré' }).click();
    assert.equal((await ng).postDataJSON().reasonCode, 'patient_refused');
    await screen.getByRole('status').getByText('Enregistré comme non administré (Refus du patient).').waitFor();
  });
});

// ---------- handover + notifications ----------
test('nurse, mobile_practitioner + patient_access: SBAR handover written with an Idempotency-Key, incoming one acknowledged; notifications bell unread count and mark as read', async () => {
  const handovers = [{ id: 'h-1', patientId: 'srv-h1', patientName: 'Synthetic Handover Patient', clinicNumber: 'MC-4001', situation: 'Synthetic: febrile overnight',
    background: 'Synthetic background', assessment: 'Synthetic assessment', recommendation: 'Synthetic: repeat obs at 08:00', writtenBy: 'uid-night-nurse', writtenAt: inMinutes(-60), status: 'open', version: 2 }];
  const notes = [
    { id: 'nt-1', category: 'medication', messageKey: 'medication_dose_overdue', refType: 'emar_task', refId: 't-9', createdAt: inMinutes(-3), readAt: null, version: 1, severity: 'urgent' },
    { id: 'nt-2', category: 'task', messageKey: 'task_assigned', createdAt: inMinutes(-90), readAt: inMinutes(-80), version: 2, severity: 'routine' },
  ];
  const api = mockApi({ mobile_practitioner: true, patient_access: true }, {
    [`GET ${PA}/patients`]: () => page1([patient('srv-h2', 'MC-4002', 'Synthetic Outgoing Patient')]),
    [`GET ${OP}/handovers`]: () => page1(handovers),
    [`GET ${OP}/handovers/h-1`]: () => ({ status: 200, body: handovers[0] }),
    [`POST ${OP}/handovers/h-1/acknowledge`]: () => { handovers[0] = { ...handovers[0], status: 'acknowledged', acknowledgedBy: 'uid-me', acknowledgedAt: NOW(), version: 3 }; return { status: 200, body: handovers[0] }; },
    [`POST ${OP}/handovers`]: (r) => {
      const h = { ...r.body, id: 'h-2', patientName: 'Synthetic Outgoing Patient', clinicNumber: 'MC-4002', writtenBy: 'uid-me', writtenAt: NOW(), status: 'open', version: 1 };
      handovers.push(h);
      return { status: 201, body: h };
    },
    'GET /api/v1/platform/my-notifications': () => ({ status: 200, body: { items: notes, nextCursor: null, unread: notes.filter((n) => !n.readAt).length } }),
    'POST /api/v1/platform/my-notifications/nt-1/read': () => { notes[0] = { ...notes[0], readAt: NOW(), version: 2 }; return { status: 200, body: notes[0] }; },
  });
  await scenario('nurse_handover_notifications', api, 'triage_nurse', async (page) => {
    // Notifications bell: unread count, mark as read.
    await page.getByTestId('notifications-badge').getByText('1', { exact: true }).waitFor();
    await page.getByRole('button', { name: 'Notifications, 1 unread' }).click();
    const panel = page.getByRole('dialog', { name: 'Notifications' });
    await panel.getByText('Medication dose overdue').waitFor();
    const read = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/my-notifications/nt-1/read'));
    await panel.getByRole('button', { name: 'Mark as read' }).click();
    assert.equal((await read).headers()['if-match'], '1');
    await page.getByTestId('notifications-badge').waitFor({ state: 'detached' });
    await page.keyboard.press('Escape');

    // Acknowledge the incoming handover.
    await nav(page, 'Shift handover');
    const row = page.getByTestId('handover-row').filter({ hasText: 'Synthetic Handover Patient' });
    await row.getByRole('button', { name: 'View' }).click();
    await page.getByText('Synthetic: repeat obs at 08:00').waitFor();
    const ack = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OP}/handovers/h-1/acknowledge`));
    await page.getByRole('button', { name: 'Acknowledge' }).click();
    assert.equal((await ack).headers()['if-match'], '2');
    await page.getByRole('status').getByText('Handover acknowledged.').waitFor();

    // Write a handover (SBAR) for the next shift.
    await page.getByRole('button', { name: 'Write handover' }).click();
    const picker = page.getByTestId('handover-patient-picker');
    await picker.getByRole('textbox').fill('Synthetic');
    await picker.getByRole('button', { name: 'Search patients' }).click();
    await picker.getByRole('button', { name: /Synthetic Outgoing Patient/ }).click();
    await page.getByLabel(/^Situation/).fill('Synthetic: stable, afebrile');
    await page.getByLabel(/^Background/).fill('Synthetic: day 2 of antibiotics');
    await page.getByLabel(/^Assessment/).fill('Synthetic: improving');
    await page.getByLabel(/^Recommendation/).fill('Synthetic: obs every 4 h');
    const w = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OP}/handovers`));
    await page.getByRole('button', { name: 'Save handover' }).click();
    const wr = await w;
    assert.match(wr.headers()['idempotency-key'] ?? '', /\S{8,}/);
    assert.deepEqual(wr.postDataJSON(), { patientId: 'srv-h2', situation: 'Synthetic: stable, afebrile', background: 'Synthetic: day 2 of antibiotics', assessment: 'Synthetic: improving', recommendation: 'Synthetic: obs every 4 h' });
    await page.getByRole('status').getByText('Handover saved.').waitFor();
  });
});

// ---------- my shifts ----------
test("nurse, workforce: My shifts shows today's shift and clock-in POSTs with If-Match and an Idempotency-Key", async () => {
  const shift = { id: 'sh-1', startTime: inMinutes(-30), endTime: inMinutes(450), role: 'triage_nurse', assignedArea: 'Synthetic Ward A', status: 'scheduled', version: 1 };
  let clocked = false;
  const detail = () => ({ shift: clocked ? { ...shift, status: 'active', version: 2 } : shift, attendance: clocked ? { clockInServerAt: NOW(), clockInDeviceAt: NOW() } : null,
    flags: {}, colleagues: ['Synthetic Colleague'], clockEnabled: true, canClockIn: !clocked, canClockOut: clocked });
  const api = mockApi({ workforce: true }, {
    [`GET ${WF}/my-shifts/today`]: () => ({ status: 200, body: { shift: detail() } }),
    [`GET ${WF}/my-shifts/hours`]: (r) => ({ status: 200, body: { from: r.query.get('from'), to: r.query.get('to'), scheduledMinutes: 480, workedMinutes: 0, shiftCount: 1 } }),
    [`GET ${WF}/my-shifts`]: () => page1([shift]),
    [`GET ${WF}/my-time-off`]: () => page1([]),
    [`GET ${WF}/my-unavailability`]: () => ({ status: 200, body: { items: [] } }),
    [`POST ${WF}/my-shifts/sh-1/clock-in`]: () => { clocked = true; return { status: 200, body: detail() }; },
  });
  await scenario('nurse_my_shifts', api, 'triage_nurse', async (page) => {
    await nav(page, 'My shifts and leave');
    const today = page.getByTestId('today-shift');
    await today.getByText(/Synthetic Ward A/).waitFor();
    const ci = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${WF}/my-shifts/sh-1/clock-in`));
    await today.getByRole('button', { name: 'Clock in' }).click();
    const r = await ci;
    assert.equal(r.headers()['if-match'], '1');
    assert.match(r.headers()['idempotency-key'] ?? '', /\S{8,}/);
    assert.ok(Date.parse(r.postDataJSON().deviceTime));
    await today.getByText(/Clocked in/).waitFor();
  });
});

// ---------- dashboard: one source ----------
test('nurse dashboard, outpatient_clinical ON: the "waiting for triage" KPI equals the waiting-triage widget (one source)', async () => {
  const queue = [
    { preconsult: preconsult('pc-1', 'srv-1', 'Synthetic Waiting One') },
    { preconsult: preconsult('pc-2', 'srv-2', 'Synthetic Waiting Two', { triageAcuity: 'emergency' }) },
    { preconsult: preconsult('pc-3', 'srv-3', 'Synthetic Triaged Three', { triageAcuity: 'urgent' }), latestVitals: vitalsRow('pc-3') },
  ];
  const api = mockApi({ outpatient_clinical: true }, { [`GET ${OP}/preconsults`]: () => page1(queue) });
  await scenario('nurse_dashboard_one_source', api, 'triage_nurse', async (page) => {
    await page.getByTestId('dash-nurse').waitFor();
    const widget = page.getByTestId('w-triage');
    await widget.getByText('Synthetic Waiting One').waitFor();
    await page.waitForFunction(() => /^\d+$/.test(document.querySelector('[data-testid="kpi-nurse-triage"] .text-3xl')?.textContent ?? ''));
    const kpi = await valueOf(page.getByTestId('kpi-nurse-triage').locator('.text-3xl'));
    const w = await valueOf(widget.getByTestId('widget-value'));
    assert.equal(kpi, '2');
    assert.equal(w, kpi, 'KPI tile and widget read the same queue');
    assert.equal(await valueOf(page.getByTestId('w-triaged').getByTestId('widget-value')), '1');
    assert.equal(await valueOf(page.getByTestId('kpi-nurse-acuity').locator('.text-3xl')), '2', '1 emergency + 1 urgent from the same server queue');
  });
});

// ---------- phone ----------
test('nurse on a phone (390x844): top bar controls do not overlap, bottom bar labels are distinct, no horizontal scroll', async () => {
  const api = mockApi({ hospital_operations: true, emar: true, inpatient_acute: true });
  await scenario('nurse_phone_layout', api, 'triage_nurse', async (page) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.getByTestId('dash-nurse').waitFor();
    const header = page.getByRole('banner');
    const boxes = [];
    for (const el of await header.locator('button, select, a, [data-testid="topbar-brand-mark"]').all()) {
      if (!(await el.isVisible())) continue;
      const b = await el.boundingBox();
      if (b && b.width > 0 && b.height > 0) boxes.push({ name: (await el.getAttribute('aria-label')) ?? (await el.innerText()).trim(), ...b });
    }
    assert.ok(boxes.length >= 3, 'top bar controls are visible');
    for (let i = 0; i < boxes.length; i++) {
      const a = boxes[i];
      assert.ok(a.x >= -0.5 && a.x + a.width <= 390.5, `${a.name} fits in the viewport`);
      for (let j = i + 1; j < boxes.length; j++) {
        const b = boxes[j];
        const overlapX = Math.min(a.x + a.width, b.x + b.width) - Math.max(a.x, b.x);
        const overlapY = Math.min(a.y + a.height, b.y + b.height) - Math.max(a.y, b.y);
        const nested = (a.x >= b.x && a.x + a.width <= b.x + b.width && a.y >= b.y && a.y + a.height <= b.y + b.height)
          || (b.x >= a.x && b.x + b.width <= a.x + a.width && b.y >= a.y && b.y + b.height <= a.y + a.height);
        assert.ok(nested || overlapX <= 1 || overlapY <= 1, `top bar: "${a.name}" overlaps "${b.name}"`);
      }
    }
    const labels = await page.locator('nav.fixed.bottom-0 button span').allInnerTexts();
    const trimmed = labels.map((s) => s.trim());
    assert.deepEqual(trimmed, ['Home', 'Queue', 'Vitals', 'Wards', 'Meds', 'Menu']);
    assert.equal(new Set(trimmed).size, trimmed.length, 'bottom bar labels are distinct');
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), 'no horizontal page scroll');
  });
});
