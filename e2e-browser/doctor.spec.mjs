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
import { APP, startServer, stopServer, mockApi, scenario, nav } from './harness.mjs';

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
/** m minutes ago, but never before today's local midnight (a "today" board must still show it in the first hours after midnight). */
const earlierToday = (m) => { const midnight = new Date(); midnight.setHours(0, 1, 0, 0); return new Date(Math.max(Date.now() - m * 60_000, midnight.getTime())).toISOString(); };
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
  const med = dlg.getByLabel(/^Medicine \(pharmacy stock\)/);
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

// ---------- D3 wards ----------
const localInput = (d) => { const p = (n) => String(n).padStart(2, '0'); return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`; };

test('D3 doctor, inpatient_acute + hospital_operations + mobile_practitioner + emar: admission request → bed, doctor’s review saved and signed, structured discharge (bed controls ON from the census) with If-Match, TDS × 2 days = 6 doses', async () => {
  const ward = { id: 'w-d', facilityId: 'fac-1', name: 'Synthetic Medical Ward', category: 'general', capacity: 3, version: 1 };
  const beds = [
    { id: 'b-1', facilityId: 'fac-1', wardId: 'w-d', label: 'D-BED-1', status: 'available', version: 1 },
    { id: 'b-2', facilityId: 'fac-1', wardId: 'w-d', label: 'D-BED-2', status: 'occupied', currentAdmissionId: 'adm-d1', version: 3 },
    { id: 'b-3', facilityId: 'fac-1', wardId: 'w-d', label: 'D-BED-3', status: 'available', version: 1 },
  ];
  const admissions = [{ id: 'adm-d1', facilityId: 'fac-1', patientId: 'srv-w1', patientName: 'Synthetic Ward Patient', wardId: 'w-d', bedId: 'b-2',
    admittedAt: inMinutes(-3 * 24 * 60), admittedBy: 'Dr Synthetic', provisionalDiagnosis: 'Synthetic pneumonia', status: 'admitted', version: 5 }];
  const requests = [workItem('wi-a1', 'admission', 'srv-r1', 'Synthetic Requested Patient', { detail: { provisionalDiagnosis: 'Synthetic sepsis', wardCategory: 'general' } })];
  const notes = [];
  const api = mockApi({ inpatient_acute: true, hospital_operations: true, mobile_practitioner: true, emar: true }, {
    [`GET ${IP}/wards`]: () => page1([ward]),
    [`GET ${IP}/beds`]: () => page1(beds),
    [`GET ${IP}/admissions`]: () => page1(admissions),
    // A real census body: the bed controls are ON for this facility.
    [`GET ${IP}/census`]: (r) => ok({ facilityId: r.query.get('facilityId'), signed: true, current: true, reference: 'SYN-CENSUS-1', signedBy: 'syn-nurse', signedAt: NOW(), wards: [], problems: [] }),
    [`GET ${HO}/queues/admission`]: () => page1(requests.filter((x) => x.status === 'open')),
    [`POST ${HO}/worklist-items/wi-a1/bed-assignment`]: (r) => {
      requests[0] = { ...requests[0], status: 'done', version: 2 };
      admissions.push({ id: 'adm-d2', facilityId: 'fac-1', patientId: 'srv-r1', patientName: 'Synthetic Requested Patient', wardId: 'w-d', bedId: r.body.bedId,
        admittedAt: NOW(), admittedBy: 'Dr Synthetic', provisionalDiagnosis: 'Synthetic sepsis', status: 'admitted', version: 1 });
      const i = beds.findIndex((b) => b.id === r.body.bedId);
      beds[i] = { ...beds[i], status: 'occupied', currentAdmissionId: 'adm-d2', version: beds[i].version + 1 };
      return ok({ item: requests[0], admissionId: 'adm-d2', bedId: r.body.bedId, wardId: r.body.wardId ?? null, replay: false }, 201);
    },
    [`GET ${IP}/nursing/form-records`]: () => page1([]),
    [`GET ${OP}/patients/srv-w1/progress-notes`]: () => ok({ items: notes }),
    [`POST ${OP}/progress-notes`]: (r) => {
      const n = { id: 'pn-1', patientId: r.body.patientId, patientName: 'Synthetic Ward Patient', template: r.body.template, subjective: r.body.subjective, objective: r.body.objective,
        assessment: r.body.assessment, plan: r.body.plan, status: 'draft', author: 'Dr Synthetic', createdAt: NOW(), signedAt: null, version: 1 };
      notes.unshift(n);
      return ok(n, 201);
    },
    [`POST ${OP}/progress-notes/pn-1/sign`]: () => { notes[0] = { ...notes[0], status: 'signed', signedAt: NOW(), version: 2 }; return ok(notes[0]); },
    [`POST ${IP}/admissions/adm-d1/structured-discharge`]: () => {
      admissions[0] = { ...admissions[0], status: 'discharged', dischargedAt: NOW(), version: 6 };
      beds[1] = { ...beds[1], status: 'cleaning', currentAdmissionId: null, version: 4 };
      return ok(admissions[0]);
    },
    // eMAR lists are plain arrays on the server.
    [`GET ${OM}/emar/administrations`]: () => ok([]),
    [`GET ${OM}/emar/orders`]: () => ok([]),
    [`GET ${OM}/emar/config`]: () => ok({ version: 1, windowMinutes: 60, timeCriticalWindowMinutes: 30, configured: true }),
    [`POST ${OM}/emar/orders`]: (r) => ok({ order: { id: 'eo-1', patientId: r.body.patientId, drugCode: r.body.drugCode, drugName: r.body.drugName, doseValue: r.body.doseValue,
      doseUnit: r.body.doseUnit, route: r.body.route, timeCritical: r.body.timeCritical }, tasks: r.body.scheduledTimes.map((s, i) => ({ id: `t-${i}`, orderId: 'eo-1', patientId: r.body.patientId, scheduledAt: s, status: 'scheduled' })) }, 201),
  });
  await scenario('doctor_ward', api, 'clinician', async (page) => {
    await page.goto(`${APP}/ipd`);
    await page.getByTestId('bed-b-2').getByText('Synthetic Ward Patient').waitFor();

    // Admission request → assign a bed (admits and closes the request in one step).
    const reqRow = page.getByTestId('admission-request-wi-a1');
    await reqRow.getByText('Synthetic sepsis').waitFor();
    await reqRow.getByRole('button', { name: /Assign bed and admit/ }).click();
    const assign = page.getByTestId('assign-bed-dialog');
    await assign.getByLabel(/^Ward/).selectOption('w-d');
    await assign.getByLabel(/^Bed/).selectOption('b-3');
    const ba = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${HO}/worklist-items/wi-a1/bed-assignment`));
    await assign.getByRole('button', { name: 'Admit to this bed' }).click();
    const b = await ba;
    assert.deepEqual(b.postDataJSON(), { bedId: 'b-3', wardId: 'w-d' });
    assert.match(b.headers()['idempotency-key'] ?? '', KEY);
    await page.getByTestId('bed-b-3').getByText('Synthetic Requested Patient').waitFor();
    await page.getByText('No admission request is waiting for a bed.').waitFor();

    // Doctor's review: SOAP note saved as a draft, then signed (If-Match = note version).
    const card = page.getByTestId('bed-b-2');
    await card.getByRole('button', { name: 'Doctor’s review' }).click();
    const rounds = page.getByTestId('rounds-dialog');
    const review = rounds.getByTestId('doctor-review');
    await review.getByText('No doctor’s review recorded yet.').waitFor();
    await review.getByLabel(/^Subjective/).fill('Synthetic: breathing easier');
    await review.getByLabel(/^Objective/).fill('Synthetic: RR 18, SpO2 96% on air');
    await review.getByLabel(/^Assessment/).fill('Synthetic: pneumonia improving');
    await review.getByLabel(/^Plan/).fill('Synthetic: switch to oral antibiotics, discharge tomorrow');
    const sign = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OP}/progress-notes/pn-1/sign`));
    await review.getByRole('button', { name: 'Save and sign' }).click();
    const s = await sign;
    assert.equal(s.headers()['if-match'], '1');
    const pn = posted(api, `${OP}/progress-notes`)[0];
    assert.match(pn.headers['idempotency-key'] ?? '', KEY);
    assert.deepEqual(pn.body, { patientId: 'srv-w1', template: 'ward_round', subjective: 'Synthetic: breathing easier', objective: 'Synthetic: RR 18, SpO2 96% on air',
      assessment: 'Synthetic: pneumonia improving', plan: 'Synthetic: switch to oral antibiotics, discharge tomorrow' });
    await review.getByRole('status').getByText('Review saved and signed.').waitFor();
    await review.getByTestId('progress-note-pn-1').getByText('Signed', { exact: true }).waitFor();
    await rounds.getByRole('button', { name: 'Close' }).first().click();
    await rounds.waitFor({ state: 'detached' });

    // Bed controls ON (census read): Discharge opens the structured discharge; If-Match = admission version.
    await card.getByRole('button', { name: 'Discharge', exact: true }).click();
    const sd = page.getByTestId('structured-discharge-dialog');
    await sd.waitFor();
    const sections = { 'Discharge diagnosis': 'Synthetic community-acquired pneumonia', 'Hospital course': 'Synthetic: IV antibiotics 3 days, improved',
      'Procedures': 'none', 'Medication reconciliation': 'Synthetic: amoxicillin PO 5 days; stop IV ceftriaxone', 'Condition at discharge': 'Synthetic: stable',
      'Follow-up': 'Synthetic: clinic in 7 days', 'Referrals': 'none', 'Alerts': 'Synthetic: return if breathless' };
    await sd.getByRole('button', { name: 'Sign and discharge' }).click();
    assert.equal(posted(api, '/structured-discharge').length, 0, 'every section and the signature are required');
    for (const [label, text] of Object.entries(sections)) await sd.getByLabel(new RegExp(`^${label}`)).fill(text);
    await sd.getByRole('checkbox').check();
    const dis = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${IP}/admissions/adm-d1/structured-discharge`));
    await sd.getByRole('button', { name: 'Sign and discharge' }).click();
    const d = await dis;
    assert.equal(d.headers()['if-match'], '5');
    assert.match(d.headers()['idempotency-key'] ?? '', KEY);
    assert.deepEqual(d.postDataJSON(), {
      diagnosis: sections['Discharge diagnosis'], course: sections['Hospital course'], procedures: 'none', medicationReconciliation: sections['Medication reconciliation'],
      condition: sections['Condition at discharge'], followUp: sections['Follow-up'], referrals: 'none', alerts: sections['Alerts'], signed: true,
    });
    await page.getByText(/Discharged Synthetic Ward Patient with a signed discharge summary/).waitFor();
    assert.equal(posted(api, '/admissions/adm-d1/discharge').length, 0, 'never the plain discharge when the bed controls are on');

    // Medication order: TDS for 2 days from the first dose = 6 scheduled doses, 8 h apart.
    await page.goto(`${APP}/emar`);
    const form = page.getByTestId('emar-order-form');
    await form.getByLabel(/^Patient/).selectOption('srv-r1');
    await form.getByLabel(/^Drug name/).fill('Synthetic ceftriaxone 1 g');
    await form.getByLabel(/^Drug code/).fill('SYN-CEF');
    await form.getByLabel(/^Dose/).fill('1');
    await form.getByLabel(/^Unit/).fill('g');
    await form.getByLabel(/^Route/).fill('IV');
    await form.getByLabel(/^Frequency/).selectOption('TDS');
    const first = new Date(Date.now() + 24 * 3_600_000); first.setHours(8, 0, 0, 0);
    await form.getByLabel(/^First dose time/).fill(localInput(first));
    await form.getByLabel(/^Duration \(days\)/).fill('2');
    await form.getByTestId('emar-order-schedule').getByText(/^6 doses, from/).waitFor();
    await form.getByRole('button', { name: 'Check and save order' }).click();
    await form.getByTestId('emar-order-safety').waitFor();
    const order = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OM}/emar/orders`));
    await form.getByRole('button', { name: 'Save order' }).click();
    const o = await order;
    const ob = o.postDataJSON();
    assert.match(o.headers()['idempotency-key'] ?? '', KEY);
    assert.equal(ob.patientId, 'srv-r1');
    assert.equal(ob.scheduledTimes.length, 6, 'TDS × 2 days = 6 doses');
    assert.equal(Date.parse(ob.scheduledTimes[0]), first.getTime());
    for (let i = 1; i < 6; i++) assert.equal(Date.parse(ob.scheduledTimes[i]) - Date.parse(ob.scheduledTimes[i - 1]), 8 * 3_600_000, 'every 8 h');
    assert.ok(!ob.prn, 'not a PRN order');
  });
});

// ---------- D4 ED and theatre boards ----------
test('D4 doctor, emergency + theatre + patient_access + hospital_operations: ED new visit, triage colour, assign, next step (If-Match), disposition "admitted" opens the admission request; theatre: book, next step, outcome', async () => {
  const EDV = `${OP}/emergency/visits`;
  const TH = `${IP}/theatre/cases`;
  const visits = [record('ev-1', 'emergency_visit', 'srv-e1', { status: 'treatment', version: 4,
    answers: { patientName: 'Synthetic ED Treated', arrivedAt: inMinutes(-120), arrivalMode: 'walk_in', chiefComplaint: 'Synthetic abdominal pain', triageColour: 'yellow', assignedClinician: 'Dr Synthetic Colleague' } })];
  const cases = [record('tc-1', 'theatre_case', 'srv-t1', { status: 'pacu', version: 6,
    answers: { patientName: 'Synthetic Recovery Patient', procedure: 'Synthetic appendicectomy', surgeon: 'Dr Synthetic Surgeon', room: 'Theatre 2', scheduledAt: earlierToday(180) } })];
  const patients = [patient('srv-e2', 'MC-6002', 'Synthetic ED Arrival', { gender: 'male' }), patient('srv-t2', 'MC-6003', 'Synthetic Theatre Booking')];
  const bump = (list, id, patch) => { const i = list.findIndex((x) => x.id === id); list[i] = { ...list[i], ...patch, version: list[i].version + 1, updatedAt: NOW() }; return ok(list[i]); };
  const api = mockApi({ emergency: true, theatre: true, patient_access: true, hospital_operations: true }, {
    [`GET ${PA}/patients`]: (r) => page1(patients.filter((p) => !r.query.get('q') || p.fullName.includes(r.query.get('q')))),
    [`GET ${EDV}`]: () => page1(visits),
    [`POST ${EDV}`]: (r) => { const v = record('ev-2', r.body.kind, r.body.patientId, { status: 'arrival', answers: r.body.answers }); visits.push(v); return ok(v, 201); },
    [`PUT ${EDV}/*`]: (r) => bump(visits, r.path.split('/').pop(), { answers: r.body.answers }),
    [`POST ${EDV}/*`]: (r) => bump(visits, r.path.split('/').slice(-2)[0], { status: r.body.to, ...(r.body.outcome ? { outcome: r.body.outcome, outcomeAt: NOW() } : {}) }),
    [`GET ${TH}`]: () => page1(cases),
    [`POST ${TH}`]: (r) => { const c = record('tc-2', r.body.kind, r.body.patientId, { status: 'booked', answers: r.body.answers }); cases.push(c); return ok(c, 201); },
    [`POST ${TH}/*`]: (r) => bump(cases, r.path.split('/').slice(-2)[0], { status: r.body.to, ...(r.body.outcome ? { outcome: r.body.outcome, outcomeAt: NOW() } : {}) }),
  });
  await scenario('doctor_ed_theatre', api, 'clinician', async (page) => {
    await page.goto(`${APP}/ed-board`);
    const board = page.getByTestId('ed-board');
    await board.getByText('Synthetic ED Treated').waitFor();

    // New visit (server): patient picked from the registry, arrival mode and complaint required.
    await board.getByTestId('ed-new').click();
    const nv = page.getByTestId('ed-new-visit');
    await nv.getByTestId('ed-new-patient-picker').getByRole('textbox').fill('Synthetic ED');
    await nv.getByRole('button', { name: 'Search patients' }).click();
    await nv.getByRole('button', { name: /Synthetic ED Arrival/ }).click();
    await nv.getByLabel(/^Arrival mode/).selectOption('ambulance');
    await nv.getByLabel(/^Presenting complaint/).fill('Synthetic: road traffic injury, leg pain');
    const created = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(EDV));
    await nv.getByTestId('ed-new-visit-save').click();
    const c = await created;
    assert.match(c.headers()['idempotency-key'] ?? '', KEY);
    const cb = c.postDataJSON();
    assert.equal(cb.kind, 'emergency_visit');
    assert.equal(cb.patientId, 'srv-e2');
    assert.equal(cb.answers.arrivalMode, 'ambulance');
    assert.equal(cb.answers.chiefComplaint, 'Synthetic: road traffic injury, leg pain');
    assert.ok(cb.answers.assignedClinician, 'assigned to the signed-in doctor by default');
    await nv.waitFor({ state: 'detached' });
    await board.getByText('Synthetic ED Arrival').waitFor();

    // Triage colour: PUT with If-Match.
    await board.getByRole('button', { name: 'Triage colour: Synthetic ED Arrival' }).click();
    const tri = page.getByTestId('ed-triage');
    await tri.locator('input[value="orange"]').check();
    const put = page.waitForRequest((q) => q.method() === 'PUT' && q.url().endsWith(`${EDV}/ev-2`));
    await tri.getByTestId('ed-triage-save').click();
    const p = await put;
    assert.equal(p.headers()['if-match'], '1');
    assert.equal(p.postDataJSON().answers.triageColour, 'orange');
    await tri.waitFor({ state: 'detached' });
    await board.getByTestId('ed-row').filter({ hasText: 'Synthetic ED Arrival' }).getByTestId('acuity-2').waitFor();

    // Assign (to me): PUT with the new version.
    await board.getByRole('button', { name: 'Assign clinician: Synthetic ED Arrival' }).click();
    const asg = page.getByTestId('ed-assign');
    const put2 = page.waitForRequest((q) => q.method() === 'PUT' && q.url().endsWith(`${EDV}/ev-2`));
    await asg.getByTestId('ed-assign-save').click();
    assert.equal((await put2).headers()['if-match'], '2');
    await asg.waitFor({ state: 'detached' });

    // Next step: arrival → triage, transition with If-Match.
    await board.getByRole('button', { name: 'Next step: Synthetic ED Arrival' }).click();
    const nx = page.getByTestId('ed-next');
    const step = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${EDV}/ev-2/transition`));
    await nx.getByTestId('ed-next-save').click();
    const st = await step;
    assert.deepEqual(st.postDataJSON(), { to: 'triage' });
    assert.equal(st.headers()['if-match'], '3');
    await nx.waitFor({ state: 'detached' });

    // Disposition "admitted": transition with the outcome, then the admission request opens for that patient.
    await board.getByRole('button', { name: 'Record disposition: Synthetic ED Treated' }).click();
    const dp = page.getByTestId('ed-disposition');
    await dp.locator('input[value="admit"]').check();
    const disp = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${EDV}/ev-1/transition`));
    await dp.getByTestId('ed-disposition-save').click();
    const d = await disp;
    assert.deepEqual(d.postDataJSON(), { to: 'disposition', outcome: 'admit' });
    assert.equal(d.headers()['if-match'], '4');
    const adm = page.getByTestId('admission-request-dialog');
    await adm.getByLabel(/^Reason for admission/).waitFor();
    await adm.getByRole('button', { name: 'Cancel' }).click();

    // Theatre: book a case, move it one step, record the outcome of a case in recovery.
    await page.goto(`${APP}/operating-theatre`);
    const ot = page.getByTestId('operating-theatre');
    await ot.getByText('Synthetic Recovery Patient').waitFor();
    const listDate = ot.getByLabel('List date');
    const recoveryDay = await listDate.inputValue();
    await ot.getByTestId('ot-book-open').click();
    const bk = page.getByTestId('ot-book');
    await bk.getByTestId('ot-book-patient-picker').getByRole('textbox').fill('Synthetic Theatre');
    await bk.getByRole('button', { name: 'Search patients' }).click();
    await bk.getByRole('button', { name: /Synthetic Theatre Booking/ }).click();
    await bk.getByLabel(/^Procedure/).fill('Synthetic hernia repair');
    if (!(await bk.getByLabel(/^Surgeon/).inputValue())) await bk.getByLabel(/^Surgeon/).fill('Dr Synthetic Surgeon');
    await bk.getByLabel(/^Theatre room/).fill('Theatre 1');
    const when = new Date(Date.now() + 60 * 60_000);
    await bk.getByLabel(/^Planned start/).fill(localInput(when));
    const booked = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(TH));
    await bk.getByTestId('ot-book-save').click();
    const bq = await booked;
    assert.match(bq.headers()['idempotency-key'] ?? '', KEY);
    assert.equal(bq.postDataJSON().kind, 'theatre_case');
    assert.equal(bq.postDataJSON().patientId, 'srv-t2');
    assert.equal(bq.postDataJSON().answers.procedure, 'Synthetic hernia repair');
    assert.equal(bq.postDataJSON().answers.room, 'Theatre 1');
    await bk.waitFor({ state: 'detached' });
    await ot.getByText('Synthetic Theatre Booking').waitFor();
    assert.equal(await listDate.inputValue(), localInput(when).slice(0, 10));
    await ot.getByRole('button', { name: 'Next step: Synthetic Theatre Booking' }).click();
    const tn = page.getByTestId('ot-next');
    const tstep = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${TH}/tc-2/transition`));
    await tn.getByTestId('ot-next-save').click();
    const ts = await tstep;
    assert.deepEqual(ts.postDataJSON(), { to: 'pre_op' });
    assert.equal(ts.headers()['if-match'], '1');
    await tn.waitFor({ state: 'detached' });

    // Booking selects its own date, which can be the next day. Return to the recovery case's list.
    await listDate.fill(recoveryDay);
    await ot.getByRole('button', { name: 'Record outcome: Synthetic Recovery Patient' }).click();
    const oc = page.getByTestId('ot-outcome');
    await oc.locator('input[value="ward"]').check();
    const out = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${TH}/tc-1/transition`));
    await oc.getByTestId('ot-outcome-save').click();
    const o = await out;
    assert.deepEqual(o.postDataJSON(), { to: 'transferred', outcome: 'ward' });
    assert.equal(o.headers()['if-match'], '6');
  });
});

// ---------- D5 results ----------
test('D5 doctor, diagnostics + mobile_practitioner: a completed critical lab result is listed to acknowledge and acknowledged (If-Match, Idempotency-Key); radiology final report signed', async () => {
  const order = { id: 'lab-c1', facilityId: 'fac-1', accessionNumber: 'ACC-SYN-1', patientId: 'srv-l1', patientName: 'Synthetic Critical Patient', clinicNumber: 'MC-7001',
    testCategory: 'biochemistry', testName: 'Serum potassium', specimenType: 'serum', specimenStatus: 'completed', urgency: 'urgent', clinicalIndication: 'Synthetic weakness',
    requestedBy: 'Dr Synthetic', requestedAt: inMinutes(-240), completedAt: inMinutes(-30), status: 'completed',
    results: [{ parameter: 'K+', value: '6.9', unit: 'mmol/L', referenceRange: '3.5-5.1', flag: 'critical' }], hasCriticalResult: true, version: 3 };
  const acks = [];
  const loop = () => ({ labOrderId: 'lab-c1', orderVersion: 3, status: 'completed', critical: true, testName: 'Serum potassium', accessionNumber: 'ACC-SYN-1', patientId: 'srv-l1',
    orderingClinician: 'Dr Synthetic', releasedAt: inMinutes(-30), activeCovers: [], acknowledgements: acks, acknowledged: acks.length > 0, canAcknowledge: acks.length === 0,
    actingAs: 'ordering', communications: [], communicated: false, escalation: { status: acks.length ? 'acknowledged' : 'pending', dueAt: inMinutes(30) }, routings: [] });
  const study = { id: 'rs-1', facilityId: 'fac-1', studyNumber: 'RAD-SYN-1', patientId: 'srv-l1', patientName: 'Synthetic Critical Patient', studyType: 'xray', bodyPart: 'Chest PA',
    orderedAt: inMinutes(-300), status: 'performed', findings: null, interpretation: null, version: 2 };
  const api = mockApi({ diagnostics: true, mobile_practitioner: true }, {
    [`GET ${DX}/lab-orders`]: () => page1([order]),
    [`GET ${OP}/lab-results/lab-c1/loop`]: () => ok(loop()),
    [`POST ${OP}/lab-results/lab-c1/acknowledgements`]: (r) => {
      const a = { id: 'ack-1', labOrderId: 'lab-c1', orderVersion: 3, patientId: 'srv-l1', acknowledgedBy: 'Dr Synthetic', acknowledgedAt: NOW(), note: r.body?.note ?? null, actingAs: 'ordering' };
      acks.push(a);
      return ok(a, 201);
    },
    [`GET ${DX}/radiology-studies`]: () => page1([study]),
    [`GET ${DX}/radiology-studies/rs-1`]: () => ok(study),
    [`POST ${DX}/radiology-studies/rs-1/final-report`]: (r) => { Object.assign(study, { status: 'completed', findings: r.body.findings, interpretation: r.body.interpretation, completedAt: NOW(), version: 3 }); return ok(study); },
  });
  await scenario('doctor_results', api, 'clinician', async (page) => {
    // Dashboard: the critical result waits for this doctor's acknowledgement.
    await page.getByTestId('dash-clinician').waitFor();
    await page.getByTestId('w-critical-ack').getByText(/Synthetic Critical Patient/).first().waitFor();

    await page.goto(`${APP}/lab`);
    const ack = page.getByTestId('lab-ack');
    await ack.getByText('Not yet acknowledged').waitFor();
    const post = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OP}/lab-results/lab-c1/acknowledgements`));
    await ack.getByRole('button', { name: 'Acknowledge critical result' }).click();
    const a = await post;
    assert.equal(a.headers()['if-match'], '3', 'If-Match is the order version the doctor reviewed');
    assert.match(a.headers()['idempotency-key'] ?? '', KEY);
    await ack.getByRole('status').getByText('Result acknowledged.').waitFor();
    await ack.getByTestId('lab-ack-by').getByText(/Acknowledged by Dr Synthetic/).waitFor();

    // Radiology: the doctor signs the final report (If-Match = the study version read just before).
    await page.goto(`${APP}/radiology`);
    await page.getByText('Chest PA').first().waitFor();
    await page.getByRole('button', { name: 'Record report' }).click();
    const dlg = page.getByRole('dialog', { name: /Radiology report/ });
    await dlg.getByLabel(/^Findings/).fill('Synthetic: right lower lobe consolidation');
    await dlg.getByLabel(/^Impression/).fill('Synthetic: right lower lobe pneumonia');
    const fin = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${DX}/radiology-studies/rs-1/final-report`));
    await dlg.getByRole('button', { name: 'Sign final report' }).click();
    const f = await fin;
    assert.equal(f.headers()['if-match'], '2');
    assert.match(f.headers()['idempotency-key'] ?? '', KEY);
    assert.deepEqual(f.postDataJSON(), { findings: 'Synthetic: right lower lobe consolidation', interpretation: 'Synthetic: right lower lobe pneumonia' });
    await dlg.waitFor({ state: 'detached' });
    await page.getByText('Synthetic: right lower lobe pneumonia').first().waitFor();
    assert.equal(api.requests.filter((r) => r.path.endsWith('/rs-1/complete')).length, 0, 'the signed final report, not the plain report');
  });
});

// ---------- D6 paediatrics ----------
const isoDay = (d) => { const p = (n) => String(n).padStart(2, '0'); return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`; };

test('D6 doctor, paediatrics (patient_access + neonatal + orders_medication + immunisation_cold_chain): child picker lists children only; no dose without a measured weight; growth saved with server z-scores; server mg/kg dose; due vaccines; IMCI colour saved', async () => {
  const NN = `${IP}/neonatal/form-records`;
  const forms = [];
  const api = mockApi({ patient_access: true, neonatal: true, orders_medication: true, immunisation_cold_chain: true }, {
    [`GET ${PA}/patients`]: () => page1([patient('srv-c1', 'MC-8001', 'Synthetic Child Ama', { age: 3 }), patient('srv-c9', 'MC-8009', 'Synthetic Adult Parent', { age: 34 })]),
    [`GET ${NN}`]: (r) => page1(forms.filter((f) => f.kind === r.query.get('kind') && f.patientId === r.query.get('patientId'))),
    [`POST ${NN}`]: (r) => { const f = record(`nf-${forms.length + 1}`, r.body.kind, r.body.patientId, { answers: r.body.answers, notes: r.body.notes ?? null }); forms.push(f); return ok(f, 201); },
    [`POST ${IP}/paediatrics/growth-zscores`]: (r) => ok({ indicator: r.body.indicator, sex: r.body.sex, ageDays: 1100, age: 36, ageUnit: 'months', zScore: -0.4,
      interpolated: false, tailAdjusted: false, referenceSetId: 'who-2006', source: 'WHO', version: '2006' }),
    [`POST ${OM}/dosing/paediatric-doses`]: (r) => ok({ mg: Math.round(r.body.weightKg * r.body.mgPerKg * 10) / 10, ml: null, guard: null, notice: 'Synthetic arithmetic' }),
    ['GET /api/v1/immunisation-cold-chain/schedule']: () => ok({ standard: 'Synthetic EPI', doses: [] }),
    ['GET /api/v1/immunisation-cold-chain/vaccinations']: () => page1([]),
    ['POST /api/v1/immunisation-cold-chain/due-calculation']: () => ok({ standard: 'Synthetic EPI', items: [{ vaccine: 'MR', dose: 2, name: 'Measles-rubella', status: 'overdue', dueFrom: '2025-02-01', overdueFrom: '2025-03-01', givenOn: null }] }),
  });
  await scenario('doctor_paediatrics', api, 'clinician', async (page) => {
    await page.goto(`${APP}/paediatrics`);
    const picker = page.getByTestId('paed-picker');
    await picker.getByText('Synthetic Child Ama').waitFor();
    assert.equal(await picker.getByText('Synthetic Adult Parent').count(), 0, 'adults are not listed unless asked');
    await picker.getByRole('button', { name: /Synthetic Child Ama/ }).click();
    await page.getByTestId('paed-selected').getByText('Synthetic Child Ama').waitFor();

    // No measured weight: no dose is calculated (nothing estimated from age).
    const dosing = page.getByTestId('paed-dosing');
    await dosing.getByTestId('paed-dosing-weight').getByText(/No measured weight/).waitFor();
    const calc = dosing.getByTestId('server-dose-calculator');
    await calc.getByText('No measured weight').waitFor();
    assert.equal(await calc.getByRole('button', { name: 'Calculate on the server' }).isDisabled(), true, 'server dose blocked without a measured weight');
    assert.equal(posted(api, '/dosing/paediatric-doses').length, 0);

    // Growth: measured weight and height, server z-scores, saved as a growth_curve form record.
    const growth = page.getByTestId('paed-growth');
    const dob = new Date(); dob.setFullYear(dob.getFullYear() - 3); dob.setMonth(dob.getMonth() - 2);
    await growth.getByLabel(/^Date of birth/).fill(isoDay(dob));
    await growth.getByLabel(/^Measured on/).fill(isoDay(new Date()));
    await growth.getByLabel(/^Weight \(kg\)/).fill('14.2');
    await growth.getByLabel(/^Length \/ height/).fill('95');
    await growth.getByLabel(/^Measured lying or standing/).selectOption('height');
    const saved = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(NN));
    await growth.getByRole('button', { name: 'Calculate z-scores and save' }).click();
    const g = (await saved).postDataJSON();
    const z = api.requests.filter((r) => r.path.endsWith('/paediatrics/growth-zscores')).map((r) => r.body.indicator).sort();
    assert.deepEqual(z, ['bmi_for_age', 'height_for_age', 'weight_for_age']);
    assert.equal(g.kind, 'growth_curve');
    assert.equal(g.patientId, 'srv-c1');
    assert.equal(g.answers.weightKg, 14.2);
    assert.equal(g.answers.zScores.weight_for_age, -0.4);
    await growth.getByText(/Measurement of .* saved\./).waitFor();

    // Dosing now uses the measured weight; the server does the mg/kg arithmetic.
    await dosing.getByTestId('paed-dosing-weight').getByText(/Weight 14\.2 kg/).waitFor();
    await calc.getByLabel('Dose (mg/kg)').fill('15');
    const dose = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OM}/dosing/paediatric-doses`));
    await calc.getByRole('button', { name: 'Calculate on the server' }).click();
    assert.deepEqual((await dose).postDataJSON(), { weightKg: 14.2, mgPerKg: 15 });
    await calc.getByTestId('server-dose-result').getByText(/213 mg/).waitFor();

    // Due vaccines from the server (needs the date of birth).
    await page.getByTestId('paed-vaccines').getByText('Measles-rubella').waitFor();

    // IMCI: cough with fast breathing at 38 months = pneumonia (yellow), saved as imci_sick_child.
    const imci = page.getByTestId('paed-imci');
    await imci.locator('input[name="imci-cough"]').first().check();
    await imci.getByLabel(/^Breaths per minute/).fill('48');
    await imci.locator('input[name="imci-diarrhoea"]').nth(1).check();
    await imci.locator('input[name="imci-fever"]').nth(1).check();
    await imci.getByLabel(/^Palmar pallor/).selectOption('none');
    await imci.getByRole('button', { name: 'Classify' }).click();
    await imci.getByTestId('imci-overall').getByText(/Yellow: specific treatment/).waitFor();
    await imci.locator('li[data-colour="yellow"]').getByText('Pneumonia', { exact: true }).waitFor();
    const im = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(NN));
    await imci.getByRole('button', { name: 'Save assessment' }).click();
    const ib = (await im).postDataJSON();
    assert.equal(ib.kind, 'imci_sick_child');
    assert.equal(ib.answers.overall, 'yellow');
    await imci.getByRole('status').getByText('IMCI assessment saved.').waitFor();
  });
});

// ---------- D7 French ----------
test('D7 doctor in French (inpatient_acute + mobile_practitioner + hospital_operations): ward doctor actions, doctor’s review and the consultation labels are translated', async () => {
  const ward = { id: 'w-f', facilityId: 'fac-1', name: 'Service synthétique', category: 'general', capacity: 1, version: 1 };
  const api = mockApi({ inpatient_acute: true, mobile_practitioner: true, hospital_operations: true }, {
    [`GET ${IP}/wards`]: () => page1([ward]),
    [`GET ${IP}/beds`]: () => page1([{ id: 'b-f', facilityId: 'fac-1', wardId: 'w-f', label: 'F-LIT-1', status: 'occupied', currentAdmissionId: 'adm-f', version: 2 }]),
    [`GET ${IP}/admissions`]: () => page1([{ id: 'adm-f', facilityId: 'fac-1', patientId: 'srv-f1', patientName: 'Patient Synthétique', wardId: 'w-f', bedId: 'b-f',
      admittedAt: inMinutes(-600), admittedBy: 'Dr Synthétique', provisionalDiagnosis: 'Paludisme synthétique', status: 'admitted', version: 2 }]),
    [`GET ${IP}/census`]: () => ({ status: 403, body: { title: 'FEATURE_NOT_ENABLED', status: 403, code: 'FEATURE_NOT_ENABLED', detail: 'inpatient_bed_controls' } }),
    [`GET ${OP}/patients/srv-f1/progress-notes`]: () => ok({ items: [] }),
  });
  await scenario('doctor_french', api, 'clinician', async (page) => {
    await page.getByRole('combobox', { name: 'Language' }).selectOption('fr');
    await page.getByTestId('dash-clinician').getByText('Prêts pour la consultation').waitFor();

    // The language is not kept across a reload, so the doctor moves through the app's own menu.
    await nav(page, 'Services et hospitalisations');
    const card = page.getByTestId('bed-b-f');
    await card.getByText('Patient Synthétique').waitFor();
    for (const label of ['Visite médicale', 'Sortie', 'Changer de lit', 'Consulter']) await card.getByRole('button', { name: label, exact: true }).waitFor();
    await page.getByTestId('admission-requests').getByText('Aucune demande d’admission n’attend de lit.').waitFor();
    await card.getByRole('button', { name: 'Visite médicale', exact: true }).click();
    const review = page.getByTestId('doctor-review');
    for (const label of [/^Subjectif/, /^Objectif/, /^Évaluation/, /^Plan/]) await review.getByLabel(label).waitFor();
    await review.getByRole('button', { name: 'Enregistrer et signer' }).click();
    await review.getByRole('alert').getByText('Rédigez au moins une rubrique (subjectif, objectif, évaluation ou plan).').waitFor();
    assert.equal(posted(api, '/progress-notes').length, 0);
    await page.getByTestId('rounds-dialog').getByRole('button', { name: 'Fermer' }).first().click();

    // Consultation (device copy of the seeded patient): French labels and the French refusal.
    await page.getByTestId('rounds-dialog').waitFor({ state: 'detached' });
    assert.equal(await page.getByTestId('api-auth-banner').count(), 0, 'bed controls OFF (403 FEATURE_NOT_ENABLED on the census) is not an "access refused" banner');
    await nav(page, 'Consultation');
    const dlg = page.getByRole('dialog', { name: 'Consultation médicale' });
    await dlg.getByRole('button', { name: /Maria Elena Santos/ }).first().click();
    await dlg.getByLabel(/^Motif de consultation/).fill('');
    await dlg.getByLabel(/^Médicament \(stock de la pharmacie\)/).waitFor();
    await dlg.getByRole('button', { name: /^Demander l.hospitalisation$/ }).waitFor();
    await dlg.getByRole('button', { name: 'Enregistrer & Imprimer Fiche de Sortie' }).click();
    await dlg.getByRole('alert').getByText(/^Requis avant la signature : Motif de consultation, Résultats de l.examen, Diagnostic Principal$/).waitFor();
    assert.equal(await dlg.getByText(/Required before signing|Van Inventory|Stock du Van/).count(), 0, 'no English or "van" text left');
  });
});

// ---------- D8 other doctor screens ----------
test('D8 doctor, device only: programmes, chart, follow-ups, telehealth, templates and messaging open without errors and without demo clinical values', async () => {
  const api = mockApi({});
  await scenario('doctor_other_screens', api, 'clinician', async (page) => {
    const errors = [];
    page.on('pageerror', (e) => errors.push(String(e)));
    for (const tab of ['clinics', 'directory', 'followups', 'telehealth', 'templates', 'comm']) {
      await page.goto(`${APP}/${tab}`);
      await page.getByRole('button', { name: 'Logout' }).first().waitFor();
      await page.locator('main').getByRole('heading').first().waitFor();
      const text = await page.locator('main').innerText();
      assert.ok(!/Not authorised|Page not found/.test(text), `${tab} opens for a doctor`);
      for (const demo of ['G2P1', '2027-05-15', 'CD4 520', 'Patient examined, findings consistent', 'Mobile Medical Van']) {
        assert.ok(!text.includes(demo), `${tab}: demo value "${demo}" must not be shown`);
      }
    }
    assert.deepEqual(errors, [], 'no uncaught page error');
    assert.deepEqual(api.requests.filter((r) => r.path !== '/api/v1/platform/api-flags').map((r) => `${r.method} ${r.path}`), []);
  });
});
