/**
 * DEMO MODE (EXPO_PUBLIC_DEMO=1 only; never in store builds): a fake backend with SYNTHETIC data, used for
 * screenshots and UI review without a server. All names and numbers are invented.
 */
import type { TokenSet } from '../auth/session';

export const DEMO = process.env.EXPO_PUBLIC_DEMO === '1';

function b64url(s: string) {
  const B = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
  const bytes = Array.from(unescape(encodeURIComponent(s)), (c) => c.charCodeAt(0));
  let out = '';
  for (let i = 0; i < bytes.length; i += 3) {
    const n = (bytes[i]! << 16) | ((bytes[i + 1] ?? 0) << 8) | (bytes[i + 2] ?? 0);
    out += B[(n >> 18) & 63]! + B[(n >> 12) & 63]! + (i + 1 < bytes.length ? B[(n >> 6) & 63]! : '') + (i + 2 < bytes.length ? B[n & 63]! : '');
  }
  return out;
}

let cachedRole: string | null = null;
/** Read once at start: later redirects drop the query string. */
export function demoRole(): string {
  if (cachedRole) return cachedRole;
  cachedRole = readDemoRole();
  return cachedRole;
}
function readDemoRole(): string {
  try {
    const q = (globalThis as { location?: { search?: string } }).location?.search ?? '';
    const m = /demoRole=([a-z_]+)/.exec(q);
    if (m?.[1]) return m[1];
  } catch { /* native */ }
  return process.env.EXPO_PUBLIC_DEMO_ROLE || 'triage_nurse';
}

export function demoTokens(): TokenSet {
  const role = demoRole();
  const payload = {
    sub: 'demo-user', name: ({ patient: 'Demo Patient', clinician: 'Dr Demo', triage_nurse: 'Demo Nurse', pharmacist: 'Demo Pharmacist', lab_technician: 'Demo Lab Tech' } as Record<string, string>)[role] ?? 'Demo User', preferred_username: 'demo',
    realm_access: { roles: role.split(',') }, tenant_id: 'demo-tenant', allowed_facility_ids: ['FAC-DEMO-1'], amr: ['pwd', 'otp'],
  };
  return { accessToken: `x.${b64url(JSON.stringify(payload))}.x`, refreshToken: 'demo-refresh', idToken: null, expiresAt: Date.now() + 3600_000 };
}

const iso = (minAgo: number) => new Date(Date.now() - minAgo * 60_000).toISOString();
const patients = [
  { id: 'p1', clinicNumber: 'DEMO-0001', fullName: 'Amina Test', age: 34, gender: 'female', phone: '+000 000 0001', village: 'Sampleville', knownAllergies: ['Penicillin'], chronicConditions: [], registeredAt: iso(90000), version: 1, facilityId: 'FAC-DEMO-1' },
  { id: 'p2', clinicNumber: 'DEMO-0002', fullName: 'Jean Exemple', age: 61, gender: 'male', phone: '+000 000 0002', village: 'Fictown', knownAllergies: [], chronicConditions: ['Hypertension'], registeredAt: iso(50000), version: 3, facilityId: 'FAC-DEMO-1' },
  { id: 'p3', clinicNumber: 'DEMO-0003', fullName: 'Grace Placeholder', age: 7, gender: 'female', phone: '+000 000 0003', village: 'Mockford', knownAllergies: [], chronicConditions: [], registeredAt: iso(9000), version: 1, facilityId: 'FAC-DEMO-1' },
];
const TILES: Record<string, [string, number | null, string?, string?][]> = {
  triage_nurse: [['queue_waiting', 3], ['emar_doses_due', 2], ['emar_doses_overdue', 1], ['worklist_triage_open', 2], ['early_warning_alerts', null, 'not_available', 'NEWS2 is computed on request and no evaluation is stored, so there is no alert count']],
  clinician: [['queue_waiting', 3], ['critical_results_unacknowledged', 1], ['inbox_unsigned_mine', 3], ['worklist_doctor_open', 2]],
  pharmacist: [['worklist_pharmacy_open', 2], ['worklist_pharmacy_urgent', 1]],
  lab_technician: [['lab_orders_pending', 1], ['lab_orders_in_progress', 1], ['lab_orders_stat_open', 0], ['worklist_lab_open', 2]],
};
const banner = (id: string) => {
  const p = patients.find((x) => x.id === id) ?? patients[0]!;
  return { patientId: p.id, facilityId: 'FAC-DEMO-1', fullName: p.fullName, ageYears: p.age, sex: p.gender, mrn: p.clinicNumber, nationalHealthId: null,
    allergies: p.knownAllergies, allergiesRecorded: p.id !== 'p3', isolation: p.id === 'p2' ? 'active' : 'none_recorded', precautions: p.id === 'p2' ? ['contact'] : [], version: p.version };
};
const DEMO_RX = { id: 'rx1', facilityId: 'FAC-DEMO-1', patientId: 'p2', encounterId: 'e2', state: 'pharmacist_verified', verifiedBy: 'demo-pharmacist', verifiedAt: iso(30), version: 2,
  lines: [{ lineNo: 1, medicationId: 'med1', medicationName: 'Amoxicillin (demo)', dosage: '500 mg', frequency: '3× daily', durationDays: 7, quantityOrdered: 21, quantityDispensed: 0, quantityReturned: 0, instructions: 'Synthetic demo instructions' }] };
// "Continue on another device" (synthetic): one linked PC; the demo note is being edited on it, so the banner and "Take over here" show
const DEMO_LINK = { linkId: '0b6f1c1e-0000-4000-8000-00000000d001', pcLabel: 'Chrome · Windows', pcBrowser: 'Chrome', pcOs: 'Windows', phoneLabel: 'Demo phone',
  createdAt: iso(30), expiresAt: iso(-600), revokedAt: null, currentSession: false, version: 1 };
const DEMO_LEASE = { deviceLinkId: DEMO_LINK.linkId, device: 'pc', deviceLabel: 'Chrome · Windows', expiresAt: iso(-1) };
const demoDraft = (kind: string) => ({ kind, id: 'pn1', patientId: 'p1', facilityId: 'FAC-DEMO-1', step: null, status: 'open', updatedAt: iso(2), version: 3, lease: DEMO_LEASE,
  form: { template: 'soap', subjective: 'Synthetic: feels better today.', objective: 'Synthetic: afebrile.', assessment: null, plan: null } });
const DEMO_TRANSFER = { transferId: '0b6f1c1e-0000-4000-8000-00000000d002', linkId: DEMO_LINK.linkId, target: 'pc', resource: { type: 'progress_note', id: 'pn1', version: 3 }, step: null,
  facilityId: 'FAC-DEMO-1', createdAt: iso(0), expiresAt: iso(-5), acceptedAt: null, version: 1 };
const routes: [RegExp, () => unknown][] = [
  [/handoff\/links$/, () => ({ items: [DEMO_LINK] })],
  [/handoff\/transfers\/pending$/, () => ({ items: [] })],
  [/progress-notes\/[^/]+\/draft$/, () => demoDraft('progress_note')],
  [/(encounters|treatments)\/[^/]+\/draft$/, () => ({ ...demoDraft('encounter'), form: {}, lease: null })],
  // patient portal: own emergency contacts (synthetic)
  [/portal\/patients\/[^/]+\/emergency-contacts$/, () => ({ items: [{ id: 'ec1', patientId: 'p1', fullName: 'Marie Exemple (demo)', phone: '+237 600 000 001', relationship: 'sibling', primary: true, createdAt: iso(9000), version: 1 }] })],
  // shift handover (SBAR) and progress notes (synthetic)
  [/outpatient-clinical\/handovers\/[^/]+$/, () => ({ id: 'h1', facilityId: 'FAC-DEMO-1', patientId: 'p2', patientName: 'Jean Exemple', clinicNumber: 'DEMO-0002', situation: 'Synthetic: febrile overnight, now settled.', background: 'Synthetic: day 2 of IV antibiotics.', assessment: 'Synthetic: improving.', recommendation: 'Synthetic: repeat temperature at 10:00, review bloods.', writtenBy: 'other-nurse', writtenAt: iso(45), acknowledgedBy: null, acknowledgedAt: null, status: 'open', version: 1 })],
  [/outpatient-clinical\/handovers$/, () => ({ items: [
    { id: 'h1', facilityId: 'FAC-DEMO-1', patientId: 'p2', patientName: 'Jean Exemple', clinicNumber: 'DEMO-0002', situation: 'Synthetic: febrile overnight, now settled.', background: 'b', assessment: 'a', recommendation: 'r', writtenBy: 'other-nurse', writtenAt: iso(45), acknowledgedBy: null, acknowledgedAt: null, status: 'open', version: 1 },
  ], nextCursor: null })],
  [/progress-notes$/, () => ({ items: [{ id: 'pn1', facilityId: 'FAC-DEMO-1', patientId: 'p1', patientName: 'Amina Test', clinicNumber: 'DEMO-0001', template: 'soap', subjective: 'Synthetic: feels better.', objective: 'Synthetic: afebrile.', assessment: null, plan: 'Synthetic: continue.', status: 'signed', author: 'demo', createdAt: iso(300), signedAt: iso(290), version: 2 }] })],
  [/practitioner-dashboard$/, () => ({ generatedAt: iso(0), facilityId: null, roles: [demoRole()], emarWindowMinutes: 60,
    tiles: (TILES[demoRole()] ?? []).map(([key, count, status, note]) => ({ key, role: demoRole(), count, status: status ?? 'ok', note: note ?? null })) })],
  [/patients\/(p\d)\/banner$/, () => banner(lastPath.split('/').slice(-2)[0]!)],
  [/patients\/p2\/precautions$/, () => ({ items: [
    { id: 'pr1', patientId: 'p2', facilityId: 'FAC-DEMO-1', type: 'contact', note: 'Synthetic example', startedAt: iso(600), startedBy: 'demo', endedAt: null, endedBy: null, active: true, version: 1 },
    { id: 'pr0', patientId: 'p2', facilityId: 'FAC-DEMO-1', type: 'droplet', note: null, startedAt: iso(9000), startedBy: 'demo', endedAt: iso(6000), endedBy: 'demo', active: false, version: 2 },
  ] })],
  [/patients\/p\d\/precautions$/, () => ({ items: [] })],
  [/patient-lookup$/, () => ({ items: patients.map((p) => ({ patientId: p.id, facilityId: 'FAC-DEMO-1', fullName: p.fullName, ageYears: p.age, sex: p.gender, mrn: p.clinicNumber })), nextCursor: null })],
  [/wristbands\/[^/]+$/, () => ({ wristband: { code: 'WB-DEMO-1', patientId: 'p1', facilityId: 'FAC-DEMO-1', issuedBy: 'demo', issuedAt: iso(500), active: true, revokedAt: null }, banner: banner('p1') })],
  [/lab-results\/[^/]+\/acknowledgements$/, () => ({ items: [] })],
  [/my-notifications/, () => ({ items: [
    { id: 'n1', facilityId: 'FAC-DEMO-1', category: 'result', messageKey: 'result.critical_available', refType: 'lab_order', refId: 'l2', createdAt: iso(12), readAt: null, version: 1 },
    { id: 'n2', facilityId: 'FAC-DEMO-1', category: 'medication', messageKey: 'medication.dose_overdue', refType: 'emar_administration', refId: 'm2', createdAt: iso(40), readAt: null, version: 1 },
    { id: 'n4', facilityId: 'FAC-DEMO-1', category: 'task', messageKey: 'referral.received', refType: 'referral', refId: 'r1', createdAt: iso(90), readAt: null, version: 1 },
    { id: 'n3', facilityId: 'FAC-DEMO-1', category: 'task', messageKey: 'task.assigned', refType: 'clinician_inbox_task', refId: 'i1', createdAt: iso(300), readAt: iso(200), version: 2 },
  ], nextCursor: null, unread: 3 })],
  [/identity\/me$/, () => ({ tenantId: 'demo-tenant', actorId: 'demo-user', roles: [demoRole()], facilityIds: ['FAC-DEMO-1'], mfaVerified: true, permissions: [] })],
  [/patient-access\/patients\/p\d$/, () => patients[0]],
  [/patient-access\/patients/, () => ({ items: patients, nextCursor: null })],
  [/encounters\/e1$/, () => ({ id: 'e1', patientId: 'p1', patientName: 'Amina Test', clinicNumber: 'DEMO-0001', date: iso(2000).slice(0, 10), createdAt: iso(2000), clinicianName: 'Dr Demo', clinicianRole: 'clinician', chiefComplaint: 'Fever for 3 days', examinationNotes: 'Alert, mild dehydration.', primaryDiagnosis: 'Synthetic example diagnosis', vitals: { systolicBp: 118, diastolicBp: 76, heartRate: 92, temperatureC: 38.4, spO2Percent: 97 }, labTests: [], prescriptions: [], followUpRequired: true, followUpDate: iso(-10000).slice(0, 10), followUpReason: 'Review', encounterNotes: null })],
  [/encounters/, () => ({ items: [{ id: 'e1', date: iso(2000).slice(0, 10), chiefComplaint: 'Fever for 3 days', primaryDiagnosis: 'Synthetic example diagnosis', clinicianName: 'Dr Demo' }], nextCursor: null })],
  [/vitals-history/, () => ({ items: [{ recordedAt: iso(2000), vitals: { systolicBp: 118, diastolicBp: 76, heartRate: 92, temperatureC: 38.4 } }], nextCursor: null })],
  [/patient-queue\/tickets/, () => ({ items: [
    { id: 't1', token: 'A12', patientId: 'p1', patientName: 'Amina Test', servicePointCode: 'TRIAGE', status: 'waiting', waitMinutes: 14, targetState: 'WITHIN', version: 1 },
    { id: 't2', token: 'A13', patientId: 'p2', patientName: 'Jean Exemple', servicePointCode: 'TRIAGE', status: 'waiting', waitMinutes: 41, targetState: 'EXCEEDED', version: 2 },
    { id: 't3', token: 'A10', patientId: 'p3', patientName: 'Grace Placeholder', servicePointCode: 'TRIAGE', status: 'called', waitMinutes: 3, version: 4 },
  ], nextCursor: null })],
  [/emar\/orders\//, () => ({ order: { id: 'o1', patientId: 'p2', drugCode: 'DEMO-AMOX', drugName: 'Amoxicillin (demo)', drugClass: 'antibiotic', doseValue: 500, doseUnit: 'mg', route: 'oral', timeCritical: false }, tasks: [] })],
  [/emar\/administrations/, () => [
    { id: 'm1', orderId: 'o1', patientId: 'p2', scheduledAt: iso(-20), status: 'scheduled', withinWindow: true },
    { id: 'm2', orderId: 'o1', patientId: 'p1', scheduledAt: iso(-95), status: 'scheduled', withinWindow: false },
  ]],
  [/lab-orders/, () => ({ items: [
    { id: 'l1', accessionNumber: 'ACC-DEMO-1', patientName: 'Jean Exemple', testName: 'Full blood count', urgency: 'routine', status: 'received', specimenStatus: 'received', hasCriticalResult: false, requestedAt: iso(120) },
    { id: 'l2', accessionNumber: 'ACC-DEMO-2', patientName: 'Amina Test', testName: 'Malaria RDT', urgency: 'urgent', status: 'completed', specimenStatus: 'received', hasCriticalResult: true, requestedAt: iso(60), version: 3, results: [{ parameter: 'P. falciparum antigen', value: 'Positive', unit: '', referenceRange: 'Negative', flag: 'critical' }] },
  ], nextCursor: null })],
  [/queues\//, () => ({ items: [
    { id: 'w1', queue: 'pharmacy', patientName: 'Jean Exemple', title: 'Amoxicillin (demo) 500 mg', priority: 'routine', quantity: 21, status: 'open', createdAt: iso(25), version: 1, detail: { encounterId: 'e2', medicationId: 'med1' } },
    { id: 'w2', queue: 'pharmacy', patientName: 'Amina Test', title: 'Paracetamol (demo) 500 mg', priority: 'urgent', quantity: 12, status: 'open', createdAt: iso(8), version: 1 },
  ], nextCursor: null })],
  [/clinician-inbox-tasks\/summary/, () => ({ counts: [{ taskType: 'result_sign_off', status: 'pending', count: 3 }] })],
  [/clinician-inbox-tasks/, () => ({ items: [{ id: 'i1', taskType: 'result_sign_off', priority: 'high', summaryEn: 'Sign off malaria RDT (demo)', summaryFr: 'Valider TDR paludisme (démo)', status: 'pending', createdAt: iso(30), version: 1 }], nextCursor: null })],
  [/invoices/, () => ({ items: [{ id: 'v1', invoiceNumber: 'INV-DEMO-1', patientName: 'Jean Exemple', status: 'issued', totalAmount: 15000, balanceDue: 5000, issuedAt: iso(300) }], nextCursor: null })],
  [/portal\/patients\/[^/]+\/appointments$/, () => ({ items: [{ id: 'a1', startsAt: iso(-60 * 24 * 3), visitType: 'Follow-up', providerName: 'Dr Demo', status: 'booked' }] })],
  [/portal\/patients\/[^/]+\/lab-results$/, () => ({ items: [{ id: 'r1', testName: 'Full blood count', releasedAt: iso(3000), results: 'Within reference range (synthetic)', hasCriticalResult: false }] })],
  [/portal\/patients\/[^/]+\/prescriptions$/, () => ({ items: [{ id: 'rx1', drugName: 'Amoxicillin (demo)', dose: '500 mg', frequency: '3× daily', status: 'dispensed', createdAt: iso(3000) }] })],
  [/portal\/patients\/[^/]+\/invoices$/, () => ({ items: [{ id: 'v1', invoiceNumber: 'INV-DEMO-1', status: 'issued', totalAmount: 15000, balanceDue: 5000 }] })],
  [/portal\/patients\/[^/]+\/documents$/, () => ({ items: [{ id: 'd1', title: 'Consultation summary', issuedAt: iso(3000), verificationCode: 'DEMO-CODE' }] })],
  [/portal\/patients\//, () => ({ id: 'pp1', clinicNumber: 'DEMO-0001', fullName: 'Demo Patient', ageYears: 34, gender: 'female', preferredLanguage: 'en' })],
  [/portal\/patients/, () => ({ items: [{ id: 'pp1', clinicNumber: 'DEMO-0001', fullName: 'Demo Patient', ageYears: 34, gender: 'female', preferredLanguage: 'en' }] })],
  [/notifications/, () => ({ items: [], nextCursor: null })],
  // app shell (W8): public config, policy already accepted, facility names, no privacy requests
  [/app-config\/mobile$/, () => ({ minVersion: '1.0.0', latestVersion: '1.0.0', maintenance: false, maintenanceMessage: { en: '', fr: '' }, storeUrlIos: null, storeUrlAndroid: null })],
  [/my-policy-acceptance$/, () => ({ audience: 'staff', currentVersion: '2026-11-01', policyUrl: null, acceptedVersion: '2026-11-01', acceptedAt: iso(3000), accepted: true })],
  [/my-facilities$/, () => ({ items: [{ facilityId: 'FAC-DEMO-1', name: 'Demo District Hospital' }, { facilityId: 'FAC-DEMO-2', name: 'Demo Health Centre' }] })],
  [/my-privacy-requests$/, () => ({ items: [] })],
  // pharmacy dispense review for queue item w1 (synthetic order, no real drug data beyond names)
  [/prescription-orders\/[^/]+\/dispense-review$/, () => ({
    order: DEMO_RX, patient: { patientId: 'p2', fullName: 'Jean Exemple', ageYears: 61, sex: 'male', mrn: 'DEMO-0002', allergies: [], allergiesRecorded: true, weightKg: 72 },
    activeMedications: [{ orderId: 'rx1', state: 'pharmacist_verified', medicationName: 'Amoxicillin (demo)', dosage: '500 mg', frequency: '3× daily', orderedAt: iso(40) }],
    safety: { status: 'not_configured', datasetId: null, datasetVersion: null, alerts: [], notChecked: ['interactions'], review: 'Demo: no medication-safety dataset is configured.' },
    lines: [{ lineNo: 1, itemName: 'Amoxicillin (demo) 500 mg', unit: 'capsule', remaining: 21, suggestedLot: { lotId: 'lot1', batchNumber: 'B-DEMO-1', expiryDate: '2027-06-30', onHand: 120 }, usableLots: 1, unitPriceXaf: 50, barcodes: ['05012345678900'], drugCodes: [] }],
    voidWindowMinutes: 10, overrides: [], voidable: [],
  })],
  [/prescription-orders$/, () => ({ items: [DEMO_RX], nextCursor: null })],
];

let lastPath = '';
export const demoFetch: typeof fetch = async (input, init) => {
  const url = typeof input === 'string' ? input : input instanceof URL ? input.href : (input as Request).url;
  const path = url.split('?')[0]!;
  lastPath = path;
  await new Promise((r) => setTimeout(r, 150));
  if (init?.method === 'DELETE') return new Response(null, { status: 204 });
  if (init?.method && init.method !== 'GET') {
    const body = /\/pairings\/claim$/.test(path) ? { pairingId: '0b6f1c1e-0000-4000-8000-00000000d003', expiresAt: iso(-2), choices: [27, 64, 81],
        pc: { browser: 'Chrome', os: 'Windows', label: 'Chrome · Windows', ip: '192.0.2.10', requestedAt: iso(0) } }
      : /\/approve$/.test(path) ? DEMO_LINK
      : /\/deny$/.test(path) ? { pairingId: '0b6f1c1e-0000-4000-8000-00000000d003', status: 'denied', expiresAt: iso(-2), phoneLabel: 'Demo phone', linkId: null, version: 3 }
      : /\/revocation-all$/.test(path) ? { revoked: 1 }
      : /\/revocation$/.test(path) ? { ...DEMO_LINK, revokedAt: iso(0), version: 2 }
      : /\/draft\/lease$/.test(path) ? { ...DEMO_LEASE, device: 'phone', deviceLabel: 'Demo phone' }
      : /\/draft$/.test(path) ? { ...demoDraft('progress_note'), lease: null, version: 4 }
      : /handoff\/transfers$/.test(path) || /\/acceptance$/.test(path) ? DEMO_TRANSFER
      : /\/wristbands$/.test(path) ? { code: 'WB-DEMO-2', patientId: 'p1', facilityId: 'FAC-DEMO-1', issuedBy: 'demo', issuedAt: iso(0), active: true, revokedAt: null }
      : /\/precautions$/.test(path) ? { id: 'pr2', patientId: 'p1', facilityId: 'FAC-DEMO-1', type: 'droplet', note: null, startedAt: iso(0), startedBy: 'demo', endedAt: null, endedBy: null, active: true, version: 1 }
      : /acknowledgements$/.test(path) ? { id: 'ack1', labOrderId: 'l2', orderVersion: 3, facilityId: 'FAC-DEMO-1', patientId: 'p1', acknowledgedBy: 'demo-user', acknowledgedAt: iso(0), note: null }
      : { id: 'demo', status: 'ok' };
    return new Response(JSON.stringify(body), { status: 201, headers: { 'Content-Type': 'application/json' } });
  }
  const hit = routes.find(([re]) => re.test(path));
  if (!hit) return new Response(JSON.stringify({ title: 'Not Found', status: 404 }), { status: 404, headers: { 'Content-Type': 'application/problem+json' } });
  return new Response(JSON.stringify(hit[1]()), { status: 200, headers: { 'Content-Type': 'application/json' } });
};
