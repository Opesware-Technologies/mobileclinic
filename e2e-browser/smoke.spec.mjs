/**
 * Browser smoke tests (D270-D272): run with `npm run e2e:browser`. Not part of `npx vitest run`.
 * One module flag ON at a time against an in-process mock of the typed API; synthetic data only; no sleeps.
 */
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { startServer, stopServer, mockApi, scenario, nav, openTab } from './harness.mjs';

before(startServer);
after(stopServer);

const patient = (id, clinicNumber, fullName) => ({
  id, clinicNumber, fullName, registeredAt: '2026-11-01T10:00:00Z', version: 1, facilityId: null,
  age: 40, gender: 'female', phone: '+237 600 000 000', village: 'Synthetic Village', knownAllergies: [], chronicConditions: [],
});

test('flag OFF: offline registration still works and the patient is listed', async () => {
  const api = mockApi({});
  await scenario('flag_off_offline_registration', api, 'admin', async (page) => {
    await nav(page, 'Patient directory');
    await page.getByRole('button', { name: 'Register patient' }).click();
    await page.getByPlaceholder('e.g. Fatima Diallo').fill('Synthetic Offline Newcomer');
    await page.getByRole('button', { name: 'Save patient' }).click();
    await page.getByText('Synthetic Offline Newcomer').first().waitFor();
    assert.equal(api.requests.filter((r) => r.path.startsWith('/api/v1/patient-access')).length, 0);
  });
});

test('patient_access ON: list from the API, registration POSTs with an Idempotency-Key', async () => {
  const api = mockApi({ patient_access: true }, {
    'GET /api/v1/patient-access/patients': () => ({ status: 200, body: { items: [patient('srv-1', 'MC-0900', 'Synthetic Server Patient')], nextCursor: null } }),
    'POST /api/v1/patient-access/patients': (r) => ({ status: 201, body: patient('srv-2', 'MC-0901', r.body.fullName) }),
  });
  await scenario('patients_api', api, 'admin', async (page) => {
    await nav(page, 'Patient directory');
    await page.getByText('Synthetic Server Patient').first().waitFor();
    await page.getByRole('button', { name: 'Register patient' }).click();
    await page.getByPlaceholder('e.g. Fatima Diallo').fill('Synthetic Api Newcomer');
    const sent = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/api/v1/patient-access/patients'));
    await page.getByRole('button', { name: 'Save patient' }).click();
    await sent;
    await page.getByText('Synthetic Api Newcomer').first().waitFor();
    const post = api.requests.find((r) => r.method === 'POST' && r.path === '/api/v1/patient-access/patients');
    assert.ok(post, 'registration POST sent');
    assert.match(post.headers['idempotency-key'] ?? '', /\S{8,}/);
    assert.equal(post.body.fullName, 'Synthetic Api Newcomer');
  });
});

test('keys ON: API key shown once in the dialog and absent from storage after close', async () => {
  const FULL_KEY = 'opk_synth001_SYNTHETIC-not-a-real-secret';
  const keyView = { id: 'k1', clientId: 'c1', prefix: 'synth001', scopes: [{ product: 'clinical-records', access: 'read' }], status: 'active', createdAt: '2026-11-14T00:00:00Z', expiresAt: '2027-02-12' };
  const api = mockApi({ keys: true }, {
    'GET /api/v1/platform/api-clients': () => ({ status: 200, body: { items: [{ id: 'c1', name: 'Synthetic LIS', status: 'active', facilityIds: [], createdAt: '2026-11-14T00:00:00Z' }], nextCursor: null } }),
    'GET /api/v1/platform/api-clients/c1/keys': () => ({ status: 200, body: { items: [keyView], nextCursor: null } }),
    'POST /api/v1/platform/api-clients/c1/keys': () => ({ status: 201, body: { key: keyView, apiKey: FULL_KEY } }),
  });
  await scenario('api_key_one_time_secret', api, 'admin', async (page) => {
    await nav(page, 'API keys and webhooks');
    await page.getByText('Synthetic LIS').click();
    await page.getByRole('button', { name: 'Issue key' }).click();
    await page.getByTestId('one-time-secret').getByText(FULL_KEY).waitFor();
    await page.getByRole('button', { name: 'I have stored it' }).click();
    await page.getByTestId('one-time-secret').waitFor({ state: 'detached' });
    const stored = await page.evaluate(() => JSON.stringify({ ...localStorage }) + JSON.stringify({ ...sessionStorage }));
    assert.ok(!stored.includes(FULL_KEY), 'full key must not be in local/session storage');
    assert.equal(await page.getByText(FULL_KEY).count(), 0);
  });
});

test('patient_access ON: data import requires a dry run before the real run', async () => {
  const report = (dryRun) => ({ runId: dryRun ? 'dry-1' : 'real-1', dryRun, facilityId: 'fac-1', reconciled: true,
    entities: [{ entity: 'patients', source: 2, imported: 1, skippedExisting: 0, rejected: 1, rejections: [{ id: 'p-bad', reason: 'missing date of birth' }], sourceChecksum: 'abcdef1234567890', targetChecksum: 'abcdef1234567890', checksumMatch: true }] });
  const api = mockApi({ patient_access: true }, { 'POST /api/v1/patient-access/migrations': (r) => ({ status: 200, body: report(r.body.dryRun) }) });
  await scenario('data_import_dry_run', api, 'admin', async (page) => {
    await nav(page, 'Legacy data import');
    await page.getByTestId('flag-states').getByText('api.patient_access: ON').waitFor();
    await page.getByLabel('Facility ID').fill('fac-1');
    await page.getByLabel('Export JSON').fill('{"patients":[]}');
    const real = page.getByRole('button', { name: 'Import for real' });
    assert.equal(await real.isDisabled(), true, 'real run disabled before a dry run');
    await page.getByRole('button', { name: 'Dry run' }).click();
    await page.getByText('missing date of birth').waitFor();
    await page.waitForFunction(() => !(document.evaluate("//button[contains(., 'Import for real')]", document, null, 9, null).singleNodeValue).disabled);
    await page.getByLabel('Export JSON').fill('{"patients":[{}]}');
    assert.equal(await real.isDisabled(), true, 'editing the data invalidates the dry run');
    assert.equal(api.requests.filter((r) => r.method === 'POST' && r.body?.dryRun === false).length, 0);
  });
});

test('401 from the API: global signed-out banner', async () => {
  const api = mockApi({ patient_access: true }, {
    'GET /api/v1/patient-access/patients': () => ({ status: 401, body: { title: 'Unauthorized', status: 401 } }),
  });
  await scenario('signed_out_banner', api, 'admin', async (page) => {
    await nav(page, 'Patient directory');
    await page.getByTestId('api-auth-banner').getByText(/Signed out/).waitFor();
  });
});

test('revenue_cycle ON: invoice created on the server, overpayment refused visibly', async () => {
  const invoices = [];
  // The clinic has set its own price (made-up number for this test): invoice lines come from the tariff list, never from code.
  const tariff = { id: 'tar-e2e-1', category: 'consultation', minsanteTariffCode: 'E2E-CONS-1', name: 'Synthetic Consultation', standardPriceXaf: 1234, cnpsCoPayPercentage: 0, subsidizedPriceXaf: 1234,
    ledgerAccountCode: 'L1', ledgerAccountName: 'Ledger', isTaxExempt: false, version: 1 };
  const api = mockApi({ revenue_cycle: true }, {
    'GET /api/v1/revenue-cycle/tariff-prices': () => ({ status: 200, body: { items: [tariff], nextCursor: null } }),
    'GET /api/v1/revenue-cycle/invoices': () => ({ status: 200, body: { items: invoices, nextCursor: null } }),
    'POST /api/v1/revenue-cycle/invoices': (r) => {
      const total = r.body.lines.reduce((s, l) => s + l.quantity * l.unitPrice, 0) - (r.body.discount ?? 0);
      const inv = { id: 'inv-e2e-1', invoiceNumber: 'INV-E2E-001', patientId: r.body.patientId, patientName: 'Synthetic Payer', issuedAt: '2026-11-14T08:00:00Z',
        dueDate: r.body.dueDate, status: 'unpaid', lines: r.body.lines.map((l) => ({ ...l, total: l.quantity * l.unitPrice })), subtotal: total, tax: 0, discount: r.body.discount ?? 0,
        totalAmount: total, balanceDue: total, version: 1 };
      invoices.push(inv);
      return { status: 201, body: inv };
    },
    'POST /api/v1/revenue-cycle/invoices/inv-e2e-1/payments': () => ({ status: 422, body: { title: 'Unprocessable', status: 422, detail: 'payment exceeds the balance due' } }),
  });
  await scenario('revenue_invoice_overpayment', api, 'admin', async (page) => {
    await nav(page, 'Revenue and billing');
    await page.getByRole('button', { name: 'New invoice', exact: true }).click();
    await page.getByLabel('Add from your price list').selectOption({ label: 'Synthetic Consultation (1,234 XAF)' });
    await page.getByRole('button', { name: 'Add line', exact: true }).click();
    const created = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/api/v1/revenue-cycle/invoices'));
    await page.getByRole('button', { name: /Issue invoice/ }).click();
    const post = await created;
    assert.equal(post.postDataJSON().lines[0].unitPrice, 1234);
    assert.match(post.headers()['idempotency-key'] ?? '', /\S{8,}/);
    await page.getByText('inv-e2e-1').first().waitFor();
    await page.getByRole('button', { name: 'Close receipt' }).click();
    await page.getByText('Synthetic Payer').first().waitFor();
    await page.getByRole('button', { name: 'Take payment', exact: true }).first().click();
    await page.getByRole('tab', { name: 'Cash', exact: true }).click();
    await page.getByLabel('Amount (XAF)').fill('999999');
    await page.getByRole('button', { name: /Record .* XAF/ }).click();
    await page.getByRole('alert').filter({ hasText: 'payment exceeds the balance due' }).first().waitFor();
  });
});

test('inpatient_acute ON: admit to a server bed and discharge, both through the API', async () => {
  const ward = { id: 'w-e2e', name: 'Synthetic Ward', category: 'general', capacity: 2, version: 1 };
  const beds = [
    { id: 'b-1', wardId: 'w-e2e', label: 'E2E-BED-1', status: 'available', version: 1 },
    { id: 'b-3', wardId: 'w-e2e', label: 'E2E-BED-3', status: 'occupied', currentAdmissionId: 'adm-1', version: 1 },
  ];
  const admissions = [{ id: 'adm-1', patientId: 'p-x', patientName: 'Synthetic Inpatient', wardId: 'w-e2e', bedId: 'b-3', admittedAt: '2026-11-01T08:00:00Z', admittedBy: 'Dr Synthetic', provisionalDiagnosis: 'Observation', status: 'admitted', version: 1 }];
  const api = mockApi({ inpatient_acute: true }, {
    'GET /api/v1/inpatient-acute/wards': () => ({ status: 200, body: { items: [ward], nextCursor: null } }),
    'GET /api/v1/inpatient-acute/beds': () => ({ status: 200, body: { items: beds, nextCursor: null } }),
    'GET /api/v1/inpatient-acute/admissions': () => ({ status: 200, body: { items: admissions, nextCursor: null } }),
    'POST /api/v1/inpatient-acute/admissions': (r) => {
      const a = { ...admissions[0], id: 'adm-2', patientId: r.body.patientId, patientName: 'Synthetic Admitted', bedId: r.body.bedId };
      beds[0] = { ...beds[0], status: 'occupied', currentAdmissionId: 'adm-2' };
      admissions.push(a);
      return { status: 201, body: a };
    },
    'POST /api/v1/inpatient-acute/admissions/adm-1/discharge': () => {
      admissions[0] = { ...admissions[0], status: 'discharged' };
      beds[1] = { ...beds[1], status: 'cleaning', currentAdmissionId: undefined };
      return { status: 200, body: admissions[0] };
    },
  });
  // Admit is clinician-only on the server (POST /admissions), so the ward screen offers it to clinicians only; nothing is pre-filled.
  await scenario('inpatient_admit_discharge', api, 'clinician', async (page) => {
    await nav(page, 'Wards and admissions');
    await page.getByText('E2E-BED-1').click();
    const pick = page.getByRole('combobox', { name: /^Patient/ });
    await pick.selectOption({ index: 1 });
    await page.getByPlaceholder('Type the diagnosis').fill('Synthetic observation');
    const admit = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/api/v1/inpatient-acute/admissions'));
    await page.getByText('Confirm Bed Assignment').click();
    const a = await admit;
    assert.equal(a.postDataJSON().bedId, 'b-1');
    assert.match(a.headers()['idempotency-key'] ?? '', /\S{8,}/);
    const bed3 = page.locator('div').filter({ hasText: 'E2E-BED-3' }).filter({ has: page.getByRole('button', { name: 'Discharge' }) }).last();
    await bed3.getByRole('button', { name: 'Discharge' }).click();
    const dis = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/admissions/adm-1/discharge'));
    await page.getByLabel('Discharge summary and instructions').fill('Synthetic discharge summary');
    await page.getByText('Confirm Discharge').click();
    await dis;
    await page.getByText(/Discharged/).first().waitFor();
    assert.equal(api.requests.filter((r) => r.path.includes('/revenue-cycle')).length, 0, 'no auto-billing in API mode');
  });
});

test('outpatient_clinical ON: triage recorded on the server, then the encounter', async () => {
  const OP = '/api/v1/outpatient-clinical';
  const queue = [];
  const api = mockApi({ outpatient_clinical: true }, {
    [`GET ${OP}/preconsults`]: () => ({ status: 200, body: { items: queue, nextCursor: null } }),
    [`POST ${OP}/preconsults`]: (r) => {
      const preconsult = { id: 'pc-e2e-1', patientId: r.body.patientId, patientName: 'Synthetic Triaged', clinicNumber: 'MC-1', reasonForVisit: r.body.reasonForVisit,
        symptoms: r.body.symptoms ?? [], durationValue: r.body.durationValue, durationUnit: r.body.durationUnit, tookPriorMedication: r.body.tookPriorMedication,
        painScore: r.body.painScore, triageAcuity: 'urgent', status: 'waiting', createdAt: '2026-11-14T10:00:00Z' };
      queue.push({ preconsult });
      return { status: 201, body: { preconsult, score: { score: 5, acuity: 'urgent', label: 'Urgent', triggers: [], rationale: '', recommendedAction: '' }, alerts: [] } };
    },
    [`POST ${OP}/encounters`]: (r) => ({ status: 201, body: { encounter: { id: 'enc-e2e-1', patientId: r.body.patientId, patientName: 'Synthetic Triaged', clinicNumber: 'MC-1',
      date: '2026-11-14', clinicianName: r.body.clinicianName, clinicianRole: r.body.clinicianRole, chiefComplaint: r.body.chiefComplaint, examinationNotes: r.body.examinationNotes,
      primaryDiagnosis: r.body.primaryDiagnosis, labTests: [], prescriptions: [], followUpRequired: false }, followUp: null, closedVisits: 1 } }),
  });
  await scenario('triage_then_encounter', api, 'clinician', async (page) => {
    await nav(page, 'Triage and vitals');
    await page.getByRole('button', { name: /Select →/i }).first().click();
    await page.getByPlaceholder('e.g. High fever, chest tightness, severe body pains, child coughing...').fill('Synthetic fever');
    // Duration is required (no invented default since the nurse audit fixes).
    await page.getByLabel('For how long have you felt this way?', { exact: true }).fill('2');
    const triage = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OP}/preconsults`));
    await page.getByRole('button', { name: /Complete Triage & Send to Doctor/i }).click();
    const t = await triage;
    assert.match(t.headers()['idempotency-key'] ?? '', /\S{8,}/);

    await nav(page, 'Consultation');
    await page.getByText('Synthetic Triaged').first().click();
    // Complaint (prefilled from triage when present) and exam notes are required: the consultation no longer saves canned text.
    const complaint = page.getByPlaceholder('Reason for this visit, in the patient’s words');
    if (!(await complaint.inputValue())) await complaint.fill('Synthetic fever');
    await page.getByPlaceholder(/^Observations on general appearance/).fill('Synthetic examination findings');
    await page.getByPlaceholder('e.g. Malaria (Uncomplicated)').fill('Synthetic Diagnosis');
    const enc = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${OP}/encounters`));
    await page.getByRole('button', { name: /Save Encounter & Generate Discharge Slip/i }).click();
    const e = await enc;
    assert.equal(e.postDataJSON().primaryDiagnosis, 'Synthetic Diagnosis');
    assert.match(e.headers()['idempotency-key'] ?? '', /\S{8,}/);
  });
});

test('platform_admin ON: tenant onboarding wizard (provision, plan flags, first admin, invoice) and a refused fee', async () => {
  const CP = '/api/v1/platform/control-plane';
  const tenant = { tenantId: 'e2e-clinic', displayName: 'Synthetic E2E Clinic', demo: false, facilityIds: ['main'], status: 'trial', planId: 'district', monthlyFeeXaf: 21000, billingCycle: 'monthly', activeModules: [] };
  const api = mockApi({ platform_admin: true }, {
    [`GET ${CP}/plans`]: () => ({ status: 200, body: [{ id: 'district', name: 'District plan', monthlyFeeXaf: 20000, apiModules: ['patient_access', 'keys'] }] }),
    [`GET ${CP}/pricing-settings`]: () => ({ status: 200, body: { settings: { minMonthlyFeeXaf: 5000, maxMonthlyFeeXaf: 55000, quarterlyDiscountPct: 5, annualDiscountPct: 10, trialMonths: 3 } } }),
    [`POST ${CP}/tenants`]: () => ({ status: 201, body: tenant }),
    [`GET ${CP}/tenants/e2e-clinic/api-flags`]: () => ({ status: 200, body: { tenantId: 'e2e-clinic', flags: ['patient_access', 'keys'].map((module) => ({ module, enabled: false, explicit: false })) } }),
    [`PUT ${CP}/tenants/e2e-clinic/api-flags/`]: (r) => ({ status: 200, body: { tenantId: 'e2e-clinic', module: r.path.split('/').pop(), enabled: true, explicit: true } }),
    [`POST ${CP}/tenants/e2e-clinic/first-admin`]: () => ({ status: 409, body: { title: 'Conflict', status: 409, detail: 'tenant already has an active admin' } }),
    [`GET ${CP}/tenants/e2e-clinic/invoice-preview`]: () => ({ status: 200, body: { tenantId: 'e2e-clinic', planId: 'district', invoice: { billingCycle: 'monthly', periodMonths: 1, monthlyFeeXaf: 21000, grossXaf: 21000, discountPct: 0, discountXaf: 0, amountDueXaf: 21000, currency: 'XAF' }, trial: { state: 'ACTIVE', daysRemaining: 90 } } }),
  });
  await scenario('tenant_onboarding_wizard', api, 'saas', async (page) => {
    await nav(page, 'Tenant Onboarding');
    await page.getByTestId('price-band').getByText(/5,000 XAF to 55,000 XAF/).waitFor();
    await page.getByRole('option', { name: /^District plan/ }).waitFor({ state: 'attached' });
    await page.getByLabel('Tenant ID (lowercase letters, digits, - _)').fill('e2e-clinic');
    await page.getByLabel('Display name').fill('Synthetic E2E Clinic');
    await page.getByLabel('MINSANTE code').fill('E2E-001');
    await page.getByLabel('Region', { exact: true }).fill('Synthetic Region');
    await page.getByLabel('District', { exact: true }).fill('Synthetic District');
    await page.getByLabel('Address').fill('1 Synthetic Road');
    await page.getByLabel('Administrator name').fill('Synthetic Admin');
    await page.getByLabel('Administrator email').fill('admin@synthetic.invalid');
    await page.getByLabel('Plan', { exact: true }).selectOption('district');
    await page.getByLabel('Billing cycle', { exact: true }).selectOption('monthly'); // required since the contract-cycle rule (#182)
    // refusal first: a fee outside the configured band never leaves the browser
    await page.getByLabel('Monthly fee in XAF').fill('999999');
    await page.getByRole('button', { name: 'Provision tenant', exact: true }).click();
    await page.getByText('The monthly fee is outside the allowed band.').waitFor();
    assert.equal(api.requests.filter((r) => r.method === 'POST').length, 0);
    await page.getByLabel('Monthly fee in XAF').fill('21000');
    const created = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${CP}/tenants`));
    await page.getByRole('button', { name: 'Provision tenant', exact: true }).click();
    const post = await created;
    assert.match(post.headers()['idempotency-key'] ?? '', /\S{8,}/);
    assert.equal(post.postDataJSON().monthlyFeeXaf, 21000);
    await page.getByTestId('entitled').getByText('patient_access, keys').waitFor();
    await page.getByRole('button', { name: 'Apply plan entitlements' }).click();
    await page.waitForFunction(() => document.querySelectorAll('[aria-label="Module flags"] li').length === 2);
    await page.getByRole('button', { name: 'Next' }).click();
    await page.getByLabel('Identity provider subject (uid)').fill('uid-e2e-1');
    await page.getByLabel('Reason (recorded in the audit trail)').fill('synthetic e2e');
    await page.getByRole('button', { name: 'Create first administrator' }).click();
    await page.getByRole('alert').filter({ hasText: 'tenant already has an active admin' }).waitFor();
    await page.getByRole('button', { name: 'Next' }).click();
    await page.getByRole('button', { name: 'Show invoice preview' }).click();
    await page.getByTestId('invoice').getByText('21,000 XAF').first().waitFor();
    const flagPuts = api.requests.filter((r) => r.method === 'PUT' && r.path.includes('/api-flags/'));
    assert.deepEqual(flagPuts.map((r) => r.path.split('/').pop()).sort(), ['keys', 'patient_access']);
    assert.ok(flagPuts.every((r) => (r.headers['idempotency-key'] ?? '').length >= 8));
    const stored = await page.evaluate(() => JSON.stringify({ ...localStorage }) + JSON.stringify({ ...sessionStorage }));
    assert.ok(!stored.includes('uid-e2e-1'), 'no onboarding data in browser storage');
  });
});

test('user memberships: role-gap warning, create, suspend with version, stale-version refusal shown', async () => {
  const UM = '/api/v1/platform/user-memberships';
  const members = [{ subjectId: 'uid-e2e-a', displayName: 'Synthetic Nurse A', status: 'active', facilityIds: ['main'], version: 3 }];
  const api = mockApi({}, {
    [`GET ${UM}`]: () => ({ status: 200, body: { items: members } }),
    [`POST ${UM}`]: (r) => { members.push({ subjectId: r.body.subjectId, displayName: r.body.displayName, status: 'active', facilityIds: r.body.facilityIds ?? [], version: 1 }); return { status: 201, body: members[members.length - 1] }; },
    [`POST ${UM}/uid-e2e-a/suspension`]: (r) => (r.body.version === 3
      ? { status: 409, body: { title: 'Conflict', status: 409, detail: 'stale version' } }
      : { status: 200, body: members[0] }),
  });
  await scenario('user_memberships', api, 'admin', async (page) => {
    await nav(page, 'User Memberships');
    await page.getByTestId('role-gap-warning').getByText(/triage nurse, pharmacist and cashier roles have no login role yet/).waitFor();
    await page.getByText('Synthetic Nurse A').waitFor();
    await page.getByLabel('Identity provider subject').fill('uid-e2e-new');
    await page.getByRole('button', { name: 'Create membership' }).click();
    await page.getByText('Synthetic uid-e2e-new').or(page.getByText('uid-e2e-new').first()).first().waitFor();
    await page.getByRole('button', { name: 'Manage uid-e2e-a' }).click();
    await page.getByRole('button', { name: 'Suspend' }).click();
    await page.getByRole('alert').filter({ hasText: 'stale version' }).waitFor();
    assert.equal(api.requests.filter((r) => r.path.endsWith('/suspension')).length, 1, 'a refused change is not retried');
    assert.equal(api.requests.find((r) => r.path.endsWith('/suspension')).body.version, 3);
  });
});

test('hospital_operations + revenue_cycle ON: pharmacy desk dispense shows the shortfall honestly, cashier desk flags the unpriced line', async () => {
  const HO = '/api/v1/hospital-operations';
  const rx = { id: 'wi-rx-1', queue: 'pharmacy', patientId: 'p-syn-1', patientName: 'Synthetic Desk Patient', title: 'Synthetic amoxicillin', priority: 'routine', status: 'open', quantity: 10, version: 1, createdAt: '2026-11-14T08:00:00Z' };
  let dispensed = false;
  const api = mockApi({ hospital_operations: true, revenue_cycle: true }, {
    [`GET ${HO}/queues/pharmacy`]: () => ({ status: 200, body: { items: dispensed ? [] : [rx], nextCursor: null } }),
    [`GET ${HO}/queues/cashier`]: () => ({ status: 200, body: { items: [{ ...rx, id: 'wi-cash-1', queue: 'cashier', title: 'Open invoice' }], nextCursor: null } }),
    [`POST ${HO}/worklist-items/wi-rx-1/dispense`]: () => { dispensed = true; return { status: 200, body: { item: { ...rx, status: 'done' }, requested: 10, deducted: 4, missing: 6, unpriced: true, replay: false } }; },
    'GET /api/v1/revenue-cycle/invoices': () => ({ status: 200, body: { items: [{ id: 'inv-1', invoiceNumber: 'INV-2026-900', patientId: 'p-syn-1', status: 'unpaid', subtotal: 0, tax: 0, discount: 0, totalAmount: 0, balanceDue: 0, version: 1,
      lines: [{ description: 'Dispensed: Synthetic amoxicillin', quantity: 4, unitPrice: 0, total: 0, category: 'pharmacy', unpriced: true }] }], nextCursor: null } }),
  });
  // Only a pharmacist dispenses (server DISPENSE_ROLES); the cashier desk is checked as the cashier.
  await scenario('desk_pharmacy_cashier', api, 'pharmacist', async (page) => {
    await nav(page, 'Dispensing queue');
    await page.getByText('Synthetic Desk Patient').first().waitFor();
    const sent = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/worklist-items/wi-rx-1/dispense'));
    await page.getByRole('button', { name: /^Dispense/ }).click();
    await sent;
    await page.getByText(/Stock shortfall: dispensed 4 of 10/).first().waitFor();
    assert.equal(api.requests.filter((r) => r.method === 'POST' && r.path.endsWith('/dispense')).length, 1);
  });
  await scenario('desk_cashier_unpriced', api, 'cashier', async (page) => {
    await nav(page, 'Cashier desk');
    await page.getByTestId('cashier-invoice').waitFor();
    await page.getByText(/1 line\(s\) are UNPRICED/).waitFor();
  });
});

test('medical_waste ON (mortuary OFF): More modules lists only the ON module; create a record, move to the next state, read the history; Idempotency-Key sent', async () => {
  const MW = '/api/v1/medical-waste';
  const type = { id: 't1', code: 'sharps', name: 'Synthetic sharps', active: true, flow: ['collected', 'stored', 'disposed'], fields: [{ name: 'bags', type: 'number' }], version: 1 };
  const records = [];
  const api = mockApi({ medical_waste: true, mortuary: false }, {
    [`GET ${MW}/catalogue`]: () => ({ status: 200, body: { items: [type], nextCursor: null } }),
    [`GET ${MW}/records`]: () => ({ status: 200, body: { items: records, nextCursor: null } }),
    [`POST ${MW}/records`]: (r) => {
      const rec = { id: 'mw-1', kind: r.body.kind, status: 'collected', title: r.body.title, payload: r.body.payload, flagged: false, version: 1, updatedAt: '2026-11-14T08:00:00Z' };
      records.push(rec);
      return { status: 201, body: rec };
    },
    [`POST ${MW}/records/mw-1/transitions`]: (r) => { Object.assign(records[0], { status: r.body.to, version: 2 }); return { status: 200, body: records[0] }; },
    [`GET ${MW}/records/mw-1/history`]: () => ({ status: 200, body: { items: [
      { fromStatus: null, toStatus: 'collected', at: '2026-11-14T08:00:00Z', actor: 'syn-admin' },
      { fromStatus: 'collected', toStatus: 'stored', at: '2026-11-14T09:00:00Z', actor: 'syn-admin' }] } }),
  });
  await scenario('register_medical_waste', api, 'admin', async (page) => {
    await page.getByRole('button', { name: 'Medical Waste Management' }).waitFor();
    assert.equal(await page.getByRole('button', { name: 'Mortuary' }).count(), 0);
    await nav(page, 'Medical Waste Management');
    await page.getByRole('heading', { name: 'Medical Waste Management' }).waitFor();
    await page.getByRole('button', { name: 'New record' }).click();
    const form = page.getByTestId('reg-form');
    await form.getByLabel('Form kind').selectOption('sharps');
    await form.getByLabel('Title').fill('Synthetic sharps box');
    await form.getByLabel('bags').fill('2');
    const sent = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${MW}/records`));
    await form.getByRole('button', { name: 'Create record' }).click();
    const req = await sent;
    assert.ok(req.headers()['idempotency-key']);
    assert.deepEqual(req.postDataJSON().payload, { bags: 2 });
    await page.getByText('Record created.').waitFor();
    const moved = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/records/mw-1/transitions'));
    await page.getByRole('button', { name: /Move to stored/ }).click();
    assert.deepEqual((await moved).postDataJSON(), { to: 'stored' });
    await page.getByText('Moved to stored.').waitFor();
    await page.getByRole('button', { name: /History: Synthetic sharps box/ }).click();
    await page.getByTestId('reg-history').getByText('syn-admin').first().waitFor();
    assert.equal(api.requests.filter((r) => r.path.startsWith('/api/v1/mortuary')).length, 0);
  });
});

test('theatre ON (emergency OFF): Clinical modules lists only the ON module; pick a patient, create a case, move it to the next step; Idempotency-Key and If-Match sent', async () => {
  const TH = '/api/v1/inpatient-acute/theatre';
  const cases = [];
  const api = mockApi({ theatre: true, patient_access: true, emergency: false }, {
    'GET /api/v1/patient-access/patients': () => ({ status: 200, body: { items: [patient('srv-7', 'MC-0700', 'Synthetic Theatre Patient')], nextCursor: null } }),
    [`GET ${TH}/cases`]: () => ({ status: 200, body: { items: cases, nextCursor: null } }),
    [`POST ${TH}/cases`]: (r) => {
      const rec = { id: 'tc-1', facilityId: 'fac-1', patientId: r.body.patientId, kind: 'theatre_case', reference: r.body.reference, status: 'booked', outcome: null, answers: r.body.answers, notes: null,
        recordedBy: 'syn-clin', recordedAt: '2026-11-14T08:00:00Z', updatedBy: 'syn-clin', updatedAt: '2026-11-14T08:00:00Z', version: 1 };
      cases.push(rec);
      return { status: 201, body: rec };
    },
    [`POST ${TH}/cases/tc-1/transition`]: (r) => { Object.assign(cases[0], { status: r.body.to, version: 2 }); return { status: 200, body: cases[0] }; },
  });
  await scenario('clinical_theatre', api, 'clinician', async (page) => {
    await page.getByRole('button', { name: 'Operating Theatre, Anaesthesia & Surgery' }).waitFor();
    assert.equal(await page.getByRole('button', { name: 'Emergency Department', exact: true }).count(), 0);
    await nav(page, 'Operating Theatre, Anaesthesia & Surgery');
    await page.getByRole('heading', { name: 'Operating Theatre, Anaesthesia & Surgery' }).waitFor();
    const picker = page.getByTestId('clin-theatre-screen-picker');
    await picker.getByRole('textbox').fill('Synthetic');
    await picker.getByRole('button', { name: 'Search patients' }).click();
    await picker.getByRole('button', { name: /Synthetic Theatre Patient/ }).click();
    await page.getByTestId('clin-theatre-screen-selected').waitFor();
    await page.getByRole('button', { name: 'New record' }).click();
    const form = page.getByTestId('clin-form');
    await form.getByLabel('Reference').fill('CASE-E2E');
    await form.getByRole('button', { name: 'Add field' }).click();
    await form.getByLabel('Field name').fill('room');
    await form.getByLabel('Value').fill('Theatre 1');
    const sent = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith(`${TH}/cases`));
    await form.getByRole('button', { name: 'Create record' }).click();
    const req = await sent;
    assert.ok(req.headers()['idempotency-key']);
    assert.deepEqual(req.postDataJSON().answers, { room: 'Theatre 1' });
    assert.equal(req.postDataJSON().patientId, 'srv-7');
    await page.getByText('Record created.').waitFor();
    const moved = page.waitForRequest((q) => q.method() === 'POST' && q.url().endsWith('/cases/tc-1/transition'));
    await page.getByRole('button', { name: /Move to Pre op/ }).click();
    const t = await moved;
    assert.deepEqual(t.postDataJSON(), { to: 'pre_op' });
    assert.equal(t.headers()['if-match'], '1');
    await page.getByText('Moved to Pre op.').waitFor();
    assert.equal(api.requests.filter((r) => r.path.startsWith('/api/v1/outpatient-clinical/emergency')).length, 0);
  });
});
