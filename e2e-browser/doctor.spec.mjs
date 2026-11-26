/**
 * Doctor (`clinician`) day, end to end in the browser: run with `npm run e2e:browser`. Not part of `npx vitest run`.
 * Covers the fixes of docs/audits/CLINICIAN_ACCOUNT_AUDIT.md: required complaint / exam notes / diagnosis, ICD-10 picker, medication safety with
 * an allergy override, facility letterhead on the slip, doctor queue "Open consultation" and confirmed "Mark done", admission request → bed,
 * doctor's review (SOAP note, signed), structured discharge when the bed controls are on, multi-dose medication orders, ED and theatre board
 * actions, lab acknowledgement, radiology final report, the Paediatrics screen and one French screen.
 * Synthetic data only; in-process mock of the typed API; no sleeps.
 */
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { APP, startServer, stopServer, mockApi, scenario } from './harness.mjs';

before(startServer);
after(stopServer);

const OP = '/api/v1/outpatient-clinical';
const PA = '/api/v1/patient-access';
const HO = '/api/v1/hospital-operations';
const IP = '/api/v1/inpatient-acute';
const OM = '/api/v1/orders-medication';
const DX = '/api/v1/diagnostics';
const NOW = () => new Date().toISOString();
const inMinutes = (m) => new Date(Date.now() + m * 60_000).toISOString();
const page1 = (items) => ({ status: 200, body: { items, nextCursor: null } });
const ok = (body, status = 200) => ({ status, body });
const KEY = /\S{8,}/;
/** Waits until an input/textarea holds `value` (state set by an effect after a server read). */
const waitValue = async (loc, value) => (await loc.elementHandle()).evaluate((el, v) => new Promise((res) => {
  const tick = () => (el.value === v ? res(true) : requestAnimationFrame(tick)); tick();
}), value);

const patient = (id, clinicNumber, fullName, extra = {}) => ({
  id, clinicNumber, fullName, registeredAt: '2026-11-01T10:00:00Z', version: 1, facilityId: null,
  age: 40, gender: 'female', phone: '+237 600 000 000', village: 'Synthetic Village', knownAllergies: [], chronicConditions: [], ...extra,
});
const preconsult = (id, patientId, patientName, extra = {}) => ({
  id, patientId, patientName, clinicNumber: `MC-${id}`, reasonForVisit: 'Synthetic cough and fever', symptoms: ['cough'], durationValue: 3, durationUnit: 'days',
  tookPriorMedication: false, painScore: 3, triageAcuity: 'urgent', status: 'waiting', createdAt: NOW(), ...extra,
});
const vitalsRow = (preconsultId) => ({ id: `v-${preconsultId}`, preconsultId, recordedAt: NOW(), recordedBy: 'syn-nurse', acuity: 'urgent',
  vitals: { temperatureC: 38.4, heartRate: 96, respiratoryRate: 20, spO2Percent: 97, systolicBp: 124, diastolicBp: 78 } });
const workItem = (id, queue, patientId, patientName, extra = {}) => ({
  id, queue, patientId, patientName, title: queue === 'admission' ? 'Admission' : 'Consultation', priority: 'routine', status: 'open', version: 1, createdAt: inMinutes(-20), ...extra,
});
const record = (id, kind, patientId, extra = {}) => ({
  id, facilityId: 'fac-1', patientId, kind, reference: null, status: null, outcome: null, answers: {}, notes: null,
  recordedBy: 'syn-clin', recordedAt: NOW(), updatedBy: 'syn-clin', updatedAt: NOW(), version: 1, ...extra,
});

const consultDialog = (page) => page.getByRole('dialog', { name: 'Clinical consultation' });
const posted = (api, suffix) => api.requests.filter((r) => r.method === 'POST' && r.path.endsWith(suffix));
const indexOf = (api, method, suffix) => api.requests.findIndex((r) => r.method === method && r.path.endsWith(suffix));

/** Adds one prescription line in the consultation (medicine by name, then dose, frequency, days, quantity). */
async function addPrescription(dlg, medicine) {
  const med = dlg.getByLabel(/^Select from/);
  const value = await med.locator('option', { hasText: medicine }).first().getAttribute('value');
  await med.selectOption(value);
  await dlg.getByLabel(/^Dose( \*)?$/).fill('500 mg');
  await dlg.getByLabel(/^Frequency( \*)?$/).selectOption({ index: 3 });
  await dlg.getByLabel(/^Duration \(Days\)( \*)?$/).fill('5');
  await dlg.getByLabel(/^Qty Dispensed( \*)?$/).fill('15');
  await dlg.getByRole('button', { name: 'Add Medication to Dispense' }).click();
}

// ---------- D1 device only ----------
test('D1 doctor, device only: dashboard; consultation refuses without complaint / exam notes / diagnosis; allergy blocks until an override reason; slip has the facility letterhead; no API call', async () => {
  const api = mockApi({});
  await scenario('doctor_device_only', api, 'clinician', async (page) => {
    await page.getByTestId('dash-clinician').waitFor();
    await page.getByTestId('kpi-clinician-encounters').waitFor();

    await page.goto(`${APP}/consult`);
    const dlg = consultDialog(page);
    // Maria Elena Santos (seeded, triaged) has a recorded penicillin allergy.
    await dlg.getByRole('button', { name: /Maria Elena Santos/ }).first().click();
    await dlg.getByRole('heading', { name: 'Maria Elena Santos' }).first().waitFor();
    await dlg.getByTestId('consult-allergies').getByText('Penicillin').waitFor();

    // Nothing pre-filled but the triage reason: clear it, save → refused with the three required fields named.
    const complaint = dlg.getByPlaceholder('Reason for this visit, in the patient’s words');
    assert.ok((await complaint.inputValue()).length > 0, 'the complaint starts from the triage reason for visit');
    await complaint.fill('');
    assert.equal(await dlg.getByPlaceholder(/^Observations on general appearance/).inputValue(), '', 'no canned exam text');
    assert.equal(await dlg.getByPlaceholder('e.g. Malaria (Uncomplicated)').inputValue(), '', 'no default diagnosis');
    const save = dlg.getByRole('button', { name: 'Save Encounter & Generate Discharge Slip' });
    await save.click();
    await dlg.getByRole('alert').getByText('Required before signing: Chief complaint, Examination findings, Primary Diagnosis').waitFor();
    assert.equal(await page.getByTestId('encounter-slip').count(), 0, 'nothing saved');

    await complaint.fill('Synthetic headache and dizziness');
    await dlg.getByPlaceholder(/^Observations on general appearance/).fill('Synthetic: alert, BP raised, chest clear');
    await dlg.getByPlaceholder('e.g. Malaria (Uncomplicated)').fill('I10');
    await dlg.getByTestId('icd-suggestions').getByRole('button', { name: /^I10/ }).click();
    assert.match(await dlg.getByPlaceholder('e.g. Malaria (Uncomplicated)').inputValue(), /^I10 — /);

    // Amoxicillin to a penicillin-allergic patient: flagged, then signing blocked until a reason is typed.
    await addPrescription(dlg, 'Amoxicillin');
    await dlg.getByTestId('consult-allergy-conflicts').getByText(/Allergy conflict/).waitFor();
    await save.click();
    await dlg.getByRole('alert').getByText('An allergy conflict blocks signing. Remove the medicine or enter an override reason.').waitFor();
    assert.equal(await page.getByTestId('encounter-slip').count(), 0, 'blocked by the allergy');
    await dlg.getByLabel('Allergy override reason').fill('Synthetic: tolerated amoxicillin last year, rash history unclear');
    await save.click();

    const slip = page.getByTestId('encounter-slip');
    await slip.waitFor();
    const facility = (await slip.getByTestId('slip-facility').innerText()).trim();
    assert.ok(facility.length > 0, 'slip shows the facility name');
    assert.ok(!/Mobile Medical Van/i.test(await slip.innerText()), 'no "Mobile Medical Van" header');
    const stored = await page.evaluate(() => JSON.stringify({ ...localStorage }));
    assert.ok(stored.includes('Allergy override: Synthetic: tolerated amoxicillin'), 'the override reason is recorded with the encounter');

    const other = api.requests.filter((r) => r.path !== '/api/v1/platform/api-flags');
    assert.deepEqual(other.map((r) => `${r.method} ${r.path}`), [], 'device-only mode sends nothing but the flag read');
  });
});

// ---------- D2 server consultation from the doctor queue ----------
test('D2 doctor, outpatient_clinical + orders_medication + hospital_operations + patient_access: queue → Open consultation, ICD code, server safety check before the prescription order, confirmed Mark done, admission request', async () => {
  const patients = [patient('srv-d1', 'MC-5001', 'Synthetic Queue Patient'), patient('srv-d2', 'MC-5002', 'Synthetic Second Patient', { gender: 'male' })];
  const pcs = [{ preconsult: preconsult('pc-d1', 'srv-d1', 'Synthetic Queue Patient'), latestVitals: vitalsRow('pc-d1') },
    { preconsult: preconsult('pc-d2', 'srv-d2', 'Synthetic Second Patient', { triageAcuity: 'routine' }), latestVitals: vitalsRow('pc-d2') }];
  const desk = [workItem('wi-d1', 'doctor', 'srv-d1', 'Synthetic Queue Patient'), workItem('wi-d2', 'doctor', 'srv-d2', 'Synthetic Second Patient')];
  const lot = { id: 'lot-amox', facilityId: 'fac-1', name: 'Synthetic Amoxicillin 500mg', genericName: 'Amoxicillin', category: 'antibiotic', form: 'tablet', unit: 'tablets',
    minThreshold: 10, thresholdState: 'set', batchNumber: 'B-1', expiryDate: '2028-01-01', stockQuantity: 200, status: 'available', usable: true, lowStock: false, expired: false, version: 1 };
  const api = mockApi({ outpatient_clinical: true, orders_medication: true, hospital_operations: true, patient_access: true }, {
    [`GET ${PA}/patients`]: () => page1(patients),
    [`GET ${OP}/preconsults`]: () => page1(pcs),
    [`GET ${HO}/queues/doctor`]: () => page1(desk.filter((d) => d.status === 'open')),
    [`POST ${HO}/worklist-items/wi-d2/complete`]: () => { desk[1] = { ...desk[1], status: 'done', version: 2 }; return ok(desk[1]); },
    [`GET ${OM}/stock-lots`]: () => page1([lot]),
    [`POST ${OM}/medication-safety/checks`]: () => ok({ dataset: { id: 'ds-1', version: 1, source: 'Synthetic', sourceVersion: '1', licence: 'synthetic', entryCount: 10, active: true,
      importedBy: 'syn-admin', importedAt: NOW(), contentSha256: 'x', replay: false }, findings: [], notChecked: [], review: 'Synthetic review' }),
    [`POST ${OP}/encounters`]: (r) => ok({ encounter: { id: 'enc-d1', patientId: r.body.patientId, patientName: 'Synthetic Queue Patient', clinicNumber: 'MC-5001',
      date: NOW().slice(0, 10), createdAt: NOW(), clinicianName: r.body.clinicianName, clinicianRole: r.body.clinicianRole, chiefComplaint: r.body.chiefComplaint,
      examinationNotes: r.body.examinationNotes, primaryDiagnosis: r.body.primaryDiagnosis, labTests: [], prescriptions: [], followUpRequired: false }, followUp: null, closedVisits: 1 }, 201),
    [`POST ${OM}/prescription-orders`]: (r) => ok({ id: 'rx-d1', facilityId: 'fac-1', patientId: 'srv-d1', encounterId: r.body.encounterId, state: 'ordered', origin: 'native',
      createdAt: NOW(), updatedAt: NOW(), version: 1, lines: r.body.lines.map((l, i) => ({ id: `l-${i}`, ...l })) }, 201),
    [`POST ${HO}/admission-requests`]: (r) => ok(workItem('wi-adm', 'admission', r.body.patientId, 'Synthetic Queue Patient', { detail: { provisionalDiagnosis: r.body.provisionalDiagnosis } }), 201),
  });
  await scenario('doctor_queue_consult_server', api, 'clinician', async (page) => {
    await page.goto(`${APP}/desk-doctor`);
    await page.getByText('Synthetic Second Patient').first().waitFor();

    // Mark done closes the item without an encounter: confirmed first.
    await page.getByRole('button', { name: 'Mark done Synthetic Second Patient' }).click();
    const confirm = page.getByTestId('desk-confirm-done');
    await confirm.getByText(/no consultation is recorded/).waitFor();
    assert.equal(posted(api, '/worklist-items/wi-d2/complete').length, 0, 'nothing closed before the confirmation');
    const done = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${HO}/worklist-items/wi-d2/complete`));
    await confirm.getByRole('button', { name: 'Mark done without a consultation' }).click();
    await done;
    await page.getByRole('button', { name: 'Mark done Synthetic Second Patient' }).waitFor({ state: 'detached' });

    // Open consultation opens the consultation with that patient.
    await page.getByRole('button', { name: 'Open consultation Synthetic Queue Patient' }).click();
    await page.waitForURL(/\/consult$/);
    const dlg = consultDialog(page);
    await dlg.getByRole('heading', { name: 'Synthetic Queue Patient' }).first().waitFor();
    // The complaint starts from the triage reason for visit once the server queue is read.
    await waitValue(dlg.getByPlaceholder('Reason for this visit, in the patient’s words'), 'Synthetic cough and fever');

    // Request admission from the consultation (hospital_operations): POST with an Idempotency-Key.
    await dlg.getByTestId('consult-request-admission').click();
    const adm = page.getByTestId('admission-request-dialog');
    await adm.getByLabel(/^Reason for admission/).fill('Synthetic: community-acquired pneumonia, hypoxic');
    await adm.getByLabel(/^Preferred ward/).selectOption('general');
    const admReq = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${HO}/admission-requests`));
    await adm.getByRole('button', { name: 'Send to the ward' }).click();
    const ar = await admReq;
    assert.match(ar.headers()['idempotency-key'] ?? '', KEY);
    assert.deepEqual(ar.postDataJSON(), { patientId: 'srv-d1', provisionalDiagnosis: 'Synthetic: community-acquired pneumonia, hypoxic', wardCategory: 'general' });
    await adm.getByRole('status').getByText(/Request sent/).waitFor();
    await adm.getByRole('button', { name: 'Close' }).last().click();
    await adm.waitFor({ state: 'detached' });

    // Notes, ICD-10 diagnosis picked from the picker, one prescription.
    await dlg.getByPlaceholder(/^Observations on general appearance/).fill('Synthetic: crackles right base');
    await dlg.getByPlaceholder('e.g. Malaria (Uncomplicated)').fill('pneumonia');
    await dlg.getByTestId('icd-suggestions').getByRole('button', { name: /^J18\.9/ }).click();
    await addPrescription(dlg, 'Synthetic Amoxicillin');
    await dlg.getByLabel('Prescriber licence number').fill('SYN-LIC-001');
    await dlg.getByLabel('Signature reference').fill('SYN-SIG-001');
    const rx = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OM}/prescription-orders`));
    await dlg.getByRole('button', { name: 'Save Encounter & Generate Discharge Slip' }).click();
    const rq = await rx;
    await page.getByTestId('encounter-slip').waitFor();
    const enc = posted(api, `${OP}/encounters`);
    assert.equal(enc.length, 1);
    assert.match(enc[0].headers['idempotency-key'] ?? '', KEY);
    assert.match(enc[0].body.primaryDiagnosis, /^J18\.9 — /, 'primaryDiagnosis carries the ICD-10 code');
    assert.equal(enc[0].body.chiefComplaint, 'Synthetic cough and fever');
    assert.deepEqual(enc[0].body.prescriptions, [], 'server orders are the single source of the prescription');
    const safety = posted(api, '/medication-safety/checks');
    assert.equal(safety.length, 1, 'server medication-safety check called');
    assert.deepEqual(safety[0].body.proposed, [{ drug: { system: 'ATC', code: 'J01CA04' } }]);
    assert.ok(indexOf(api, 'POST', '/medication-safety/checks') < indexOf(api, 'POST', `${OP}/encounters`), 'safety check before the encounter');
    assert.ok(indexOf(api, 'POST', `${OP}/encounters`) < indexOf(api, 'POST', `${OM}/prescription-orders`), 'encounter before the order');
    const body = rq.postDataJSON();
    assert.equal(body.encounterId, 'enc-d1');
    assert.equal(body.prescriberLicenceNumber, 'SYN-LIC-001');
    assert.equal(body.lines[0].medicationId, 'lot-amox');
    assert.match(rq.headers()['idempotency-key'] ?? '', KEY);
    await page.getByTestId('encounter-slip').waitFor();
    assert.ok(!/Mobile Medical Van/i.test(await page.getByTestId('encounter-slip').innerText()));
  });
});
