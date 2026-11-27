/**
 * DEMO MODE: a fake backend with SYNTHETIC data. All names and numbers are invented.
 *  - build-time (EXPO_PUBLIC_DEMO=1): screenshots and UI audit, signed in at start;
 *  - runtime ("Try a demo" on the login screen): startDemo(role) runs a session entirely on-device. While active, every API call goes to
 *    demoFetch (never the network), tokens are demo-only (refresh token "demo-…", claim demo=true), push is never registered, and
 *    sign-out ends the demo (endDemo) and returns to the login screen.
 */
import { moduleOfPath } from '../api/capabilities';
import { useSyncExternalStore } from 'react';
import type { AppRole } from '../auth/roles';
import { resolveWorkspace } from '../workspace/catalogue';
import type { FacilityType } from '../workspace/types';
import type { TokenEndpoint, TokenSet } from '../auth/session';
import { messagingDemoRoutes } from '../messaging/demo';
import { demoShare, demoSummary } from '../achievements/fixtures';
import { worklistDemoRoutes } from '../worklist/demo';

export const DEMO = process.env.EXPO_PUBLIC_DEMO === '1';

/** Roles offered by the "Try a demo" picker (only roles the app has an experience for), with EN/FR labels. */
export const DEMO_ROLES: { role: AppRole; en: string; fr: string }[] = [
  { role: 'clinician', en: 'Doctor', fr: 'Médecin' },
  { role: 'triage_nurse', en: 'Nurse (triage)', fr: 'Infirmier(ère) (triage)' },
  { role: 'ward_nurse', en: 'Ward nurse', fr: 'Infirmier(ère) de salle' },
  { role: 'pharmacist', en: 'Pharmacist', fr: 'Pharmacien(ne)' },
  { role: 'lab_technician', en: 'Lab technician', fr: 'Technicien(ne) de laboratoire' },
  { role: 'radiographer', en: 'Radiographer', fr: 'Manipulateur(trice) radio' },
  { role: 'pharmacy_assistant', en: 'Pharmacy assistant', fr: 'Aide en pharmacie' },
  { role: 'cashier', en: 'Cashier', fr: 'Caissier(ère)' },
  { role: 'admin', en: 'Administrator', fr: 'Administrateur(trice)' },
  { role: 'patient', en: 'Patient', fr: 'Patient(e)' },
];

/** Facility types offered beside the role picker: the demo workspace follows the type (what is shown, never what is allowed). */
export const DEMO_FACILITY_TYPES: { type: FacilityType; en: string; fr: string }[] = [
  { type: 'hospital', en: 'Hospital', fr: 'Hôpital' },
  { type: 'clinic', en: 'Clinic', fr: 'Clinique' },
  { type: 'pharmacy', en: 'Pharmacy', fr: 'Pharmacie' },
  { type: 'diagnostic_centre', en: 'Diagnostic centre', fr: 'Centre de diagnostic' },
];
let demoType: FacilityType = 'hospital';
/** Facility type of the running demo (default hospital = everything). */
export const demoFacilityType = (): FacilityType => demoType;

let runtimeRole: string | null = null;
const demoListeners = new Set<() => void>();
const emitDemo = () => demoListeners.forEach((l) => l());
/** True in a build-time demo build or while a runtime demo session is active. */
export const isDemo = (): boolean => DEMO || runtimeRole !== null;
/** Starts an on-device demo as `role` (from DEMO_ROLES). The caller then hands demoTokens() to the session. */
export function startDemo(role: string, type: FacilityType = 'hospital') { runtimeRole = role; demoType = type; emitDemo(); }
/** Ends a runtime demo (sign-out). */
export function endDemo() { demoType = 'hospital'; if (runtimeRole !== null) { runtimeRole = null; emitDemo(); } }
export function subscribeDemo(fn: () => void) { demoListeners.add(fn); return () => { demoListeners.delete(fn); }; }
export function useDemoActive(): boolean { return useSyncExternalStore(subscribeDemo, isDemo, isDemo); }
/** Demo refresh tokens are recognisable and are never sent to a real server. */
export const DEMO_REFRESH_PREFIX = 'demo-refresh';
export const isDemoRefreshToken = (rt: string | null | undefined) => !!rt && rt.startsWith(DEMO_REFRESH_PREFIX);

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
  if (runtimeRole) return runtimeRole;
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
    sub: 'demo-user', name: ({ patient: 'Demo Patient', clinician: 'Dr Demo', triage_nurse: 'Demo Nurse', ward_nurse: 'Demo Ward Nurse', pharmacist: 'Demo Pharmacist', lab_technician: 'Demo Lab Tech', radiographer: 'Demo Radiographer', pharmacy_assistant: 'Demo Pharmacy Assistant', cashier: 'Demo Cashier', admin: 'Demo Administrator' } as Record<string, string>)[role] ?? 'Demo User', preferred_username: 'demo',
    realm_access: { roles: role.split(',') }, tenant_id: 'demo-tenant', allowed_facility_ids: ['FAC-DEMO-1'], amr: ['pwd', 'otp'], demo: true, iss: 'demo://on-device',
  };
  return { accessToken: `demo.${b64url(JSON.stringify(payload))}.demo`, refreshToken: `${DEMO_REFRESH_PREFIX}-${role}`, idToken: null, expiresAt: Date.now() + 3600_000 };
}

const iso = (minAgo: number) => new Date(Date.now() - minAgo * 60_000).toISOString();
const patients = [
  { id: 'p1', clinicNumber: 'DEMO-0001', fullName: 'Amina Test', age: 34, gender: 'female', phone: '+000 000 0001', village: 'Sampleville', knownAllergies: ['Penicillin'], chronicConditions: [], registeredAt: iso(90000), version: 1, facilityId: 'FAC-DEMO-1' },
  { id: 'p2', clinicNumber: 'DEMO-0002', fullName: 'Jean Exemple', age: 61, gender: 'male', phone: '+000 000 0002', village: 'Fictown', knownAllergies: [], chronicConditions: ['Hypertension'], registeredAt: iso(50000), version: 3, facilityId: 'FAC-DEMO-1' },
  { id: 'p3', clinicNumber: 'DEMO-0003', fullName: 'Grace Placeholder', age: 7, gender: 'female', phone: '+000 000 0003', village: 'Mockford', knownAllergies: [], chronicConditions: [], registeredAt: iso(9000), version: 1, facilityId: 'FAC-DEMO-1' },
];
const TILES: Record<string, [string, number | null, string?, string?][]> = {
  triage_nurse: [['queue_waiting', 3], ['emar_doses_due', 2], ['emar_doses_overdue', 1], ['worklist_triage_open', 2], ['early_warning_alerts', null, 'not_available', 'NEWS2 is computed on request and no evaluation is stored, so there is no alert count']],
  ward_nurse: [['emar_doses_due', 2], ['emar_doses_overdue', 1], ['early_warning_obs_due', 2], ['early_warning_alerts', 0]],
  clinician: [['queue_waiting', 3], ['critical_results_unacknowledged', 1], ['inbox_unsigned_mine', 3], ['worklist_doctor_open', 2]],
  pharmacist: [['worklist_pharmacy_open', 2], ['worklist_pharmacy_urgent', 1]],
  lab_technician: [['lab_orders_pending', 1], ['lab_orders_in_progress', 1], ['lab_orders_stat_open', 0], ['worklist_lab_open', 2]],
};
// tile order / severity (feat/alerting): clinical order, lower first
const TILE_SEV: Record<string, [number, string]> = {
  critical_results_unacknowledged: [10, 'urgent'], early_warning_alerts: [20, 'urgent'], early_warning_obs_due: [40, 'important'], emar_doses_overdue: [30, 'urgent'], worklist_pharmacy_urgent: [30, 'urgent'], lab_orders_stat_open: [30, 'urgent'],
  queue_waiting: [50, 'important'], worklist_doctor_open: [55, 'important'], inbox_unsigned_mine: [60, 'routine'],
};
/** Emergency codes: SYNTHETIC catalogue, clearly labelled examples (meanings are set per facility, nothing is built in). */
const DEMO_CODES = [
  { id: 'ec-demo-1', code: 'EX-ARREST', labelEn: 'Example: cardiac arrest (demo)', labelFr: 'Exemple : arrêt cardiaque (démo)', colourToken: 'danger', severity: 'emergency',
    audienceRoles: ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier'], triggerRoles: ['admin', 'clinician', 'triage_nurse'],
    responseEn: 'Demo text: follow your facility procedure.', responseFr: 'Texte de démo : suivez la procédure de votre établissement.', enabled: true, version: 1 },
  { id: 'ec-demo-2', code: 'EX-FIRE', labelEn: 'Example: fire (demo)', labelFr: 'Exemple : incendie (démo)', colourToken: 'danger', severity: 'emergency',
    audienceRoles: ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier'], triggerRoles: ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier'],
    responseEn: '', responseFr: '', enabled: true, version: 1 },
  { id: 'ec-demo-3', code: 'EX-OFF', labelEn: 'Example: disabled code (demo)', labelFr: 'Exemple : code désactivé (démo)', colourToken: 'danger', severity: 'emergency',
    audienceRoles: ['admin'], triggerRoles: ['admin'], responseEn: '', responseFr: '', enabled: false, version: 1 },
];
const demoAcked = new Set<string>();
const demoBroadcast = (id: string, codeIdx: number, minsAgo: number, locationText: string) => {
  const c = DEMO_CODES[codeIdx]!;
  return { id, codeId: c.id, code: c.code, labelEn: c.labelEn, labelFr: c.labelFr, colourToken: c.colourToken, severity: c.severity, responseEn: c.responseEn, responseFr: c.responseFr,
    facilityId: 'FAC-DEMO-1', locationText, raisedBy: 'colleague-demo', raisedAt: iso(minsAgo), recipients: 12, status: 'active', endedBy: null, endedAt: null,
    acknowledgements: 4 + (demoAcked.has(id) ? 1 : 0), acknowledgedByMe: demoAcked.has(id), version: 1 };
};
const DEMO_BROADCASTS = () => [demoBroadcast('eb-demo-1', 0, 2, 'Ward B, bay 3 (demo)')];
export const demoEmergency = { codes: DEMO_CODES, broadcasts: DEMO_BROADCASTS, acked: demoAcked };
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
const day = (d: number, h: number, m = 0) => { const x = new Date(); x.setDate(x.getDate() + d); x.setHours(h, m, 0, 0); return x.toISOString(); };
const DEMO_PROFILE = () => ({ employeeId: 'emp-demo-1', staffId: 'MB-000214', fullName: ({ patient: 'Demo Patient', clinician: 'Dr Demo Example', triage_nurse: 'Demo Nurse Example', pharmacist: 'Demo Pharmacist Example', lab_technician: 'Demo Lab Tech Example', radiographer: 'Demo Radiographer Example', cashier: 'Demo Cashier Example', admin: 'Demo Administrator Example' } as Record<string, string>)[demoRole()] ?? 'Demo Staff (synthetic)',
  title: null, department: 'Outpatients (demo)', staffRoleCode: demoRole(), facilityId: 'FAC-DEMO-1', specialty: null, hasPhoto: false, full: true, dateOfBirth: null,
  licenseNumber: 'LIC-DEMO-0001', licenseIssuingBody: 'Example Council (synthetic)', licenseExpiresOn: '2028-12-31', about: 'Synthetic demo profile. Not a real person.',
  yearsOfExperience: 6, languages: ['en', 'fr'], education: [{ degree: 'Diploma (demo)', institution: 'Example School of Health', year: 2018 }],
  workHistory: [{ employer: 'Demo District Hospital', role: 'Staff (demo)', from: '2019-01', to: null }], version: 1 });
const DEMO_SHIFTS = () => [
  { id: 'sh1', facilityId: 'FAC-DEMO-1', startTime: day(0, 7), endTime: day(0, 15), role: demoRole(), assignedArea: 'Outpatients (demo)', status: 'scheduled', version: 1 },
  { id: 'sh2', facilityId: 'FAC-DEMO-1', startTime: day(1, 7), endTime: day(1, 15), role: demoRole(), assignedArea: 'Outpatients (demo)', status: 'scheduled', version: 1 },
  { id: 'sh3', facilityId: 'FAC-DEMO-1', startTime: day(3, 19), endTime: day(4, 7), role: demoRole(), assignedArea: 'Ward B night (demo)', status: 'scheduled', version: 1 },
];
const shiftDetail = (id: string) => ({ shift: DEMO_SHIFTS().find((x) => x.id === id) ?? DEMO_SHIFTS()[0]!, attendance: null,
  flags: { late: null, lateMinutes: null, earlyLeave: null, earlyLeaveMinutes: null }, colleagues: ['Colleague Example A (demo)', 'Colleague Example B (demo)'], clockEnabled: true, canClockIn: true, canClockOut: false });
const routes: [RegExp, () => unknown][] = [
  [/handoff\/links$/, () => ({ items: [DEMO_LINK] })],
  [/handoff\/transfers\/pending$/, () => ({ items: [] })],
  [/progress-notes\/[^/]+\/draft$/, () => demoDraft('progress_note')],
  [/(encounters|treatments)\/[^/]+\/draft$/, () => ({ ...demoDraft('encounter'), form: {}, lease: null })],
  // secure messaging (synthetic)
  ...messagingDemoRoutes,
  // staff profile / staff ID (synthetic)
  [/workforce\/staff-profiles\/me$/, () => DEMO_PROFILE()],
  [/workforce\/staff-profiles$/, () => ({ items: [{ ...DEMO_PROFILE(), employeeId: 'emp-demo-2', staffId: 'MB-000215', fullName: 'Colleague Example (demo)', full: false, about: null, education: null, workHistory: null, languages: null, licenseNumber: null, licenseIssuingBody: null, licenseExpiresOn: null, yearsOfExperience: null, version: null }] })],
  // my shifts (synthetic roster)
  [/workforce\/my-shifts\/today$/, () => ({ shift: shiftDetail('sh1') })],
  [/workforce\/my-shifts\/hours$/, () => ({ from: day(-7, 0), to: day(0, 23), scheduledMinutes: 2400, workedMinutes: 2280, shiftCount: 5 })],
  [/workforce\/my-shifts\/[^/]+\/swap-options$/, () => ({ colleagues: [{ userId: 'u-demo-2', name: 'Colleague Example A (demo)', shifts: [{ id: 'sh9', startTime: day(2, 7), endTime: day(2, 15), assignedArea: 'Outpatients (demo)' }] }] })],
  [/workforce\/my-shifts\/[^/]+$/, () => shiftDetail(lastPath.split('/').pop()!)],
  [/workforce\/my-shifts$/, () => ({ items: DEMO_SHIFTS(), nextCursor: null })],
  [/workforce\/shift-swaps$/, () => ({ items: [], nextCursor: null })],
  [/workforce\/my-time-off$/, () => ({ items: [{ id: 'to1', requesterName: null, startDate: day(20, 0).slice(0, 10), endDate: day(22, 0).slice(0, 10), reason: 'Synthetic leave', status: 'pending', decisionNote: null, createdAt: iso(3000), version: 1 }], nextCursor: null })],
  [/workforce\/my-unavailability$/, () => ({ items: [] })],
  [/workforce\/shift-self-service-config$/, () => ({ clockEnabled: true, lateGraceMinutes: 10, earlyLeaveGraceMinutes: 10, reminderLeadMinutes: 60, version: 1 })],
  // my achievements (synthetic counts)
  [/workforce\/my-achievements\/shares$/, () => ({ items: [demoShare] })],
  [/workforce\/my-achievements$/, () => demoSummary('month')],
  ...worklistDemoRoutes,
  // patient portal: own emergency contacts (synthetic)
  [/portal\/patients\/[^/]+\/emergency-contacts$/, () => ({ items: [{ id: 'ec1', patientId: 'p1', fullName: 'Marie Exemple (demo)', phone: '+237 600 000 001', relationship: 'sibling', primary: true, createdAt: iso(9000), version: 1 }] })],
  // shift handover (SBAR) and progress notes (synthetic)
  [/outpatient-clinical\/handovers\/[^/]+$/, () => ({ id: 'h1', facilityId: 'FAC-DEMO-1', patientId: 'p2', patientName: 'Jean Exemple', clinicNumber: 'DEMO-0002', situation: 'Synthetic: febrile overnight, now settled.', background: 'Synthetic: day 2 of IV antibiotics.', assessment: 'Synthetic: improving.', recommendation: 'Synthetic: repeat temperature at 10:00, review bloods.', writtenBy: 'other-nurse', writtenAt: iso(45), acknowledgedBy: null, acknowledgedAt: null, status: 'open', version: 1 })],
  [/outpatient-clinical\/handovers$/, () => ({ items: [
    { id: 'h1', facilityId: 'FAC-DEMO-1', patientId: 'p2', patientName: 'Jean Exemple', clinicNumber: 'DEMO-0002', situation: 'Synthetic: febrile overnight, now settled.', background: 'b', assessment: 'a', recommendation: 'r', writtenBy: 'other-nurse', writtenAt: iso(45), acknowledgedBy: null, acknowledgedAt: null, status: 'open', version: 1 },
  ], nextCursor: null })],
  [/progress-notes$/, () => ({ items: [{ id: 'pn1', facilityId: 'FAC-DEMO-1', patientId: 'p1', patientName: 'Amina Test', clinicNumber: 'DEMO-0001', template: 'soap', subjective: 'Synthetic: feels better.', objective: 'Synthetic: afebrile.', assessment: null, plan: 'Synthetic: continue.', status: 'signed', author: 'demo', createdAt: iso(300), signedAt: iso(290), version: 2 }] })],
  [/practitioner-dashboard$/, () => ({ generatedAt: iso(0), facilityId: null, roles: [demoRole()], emarWindowMinutes: 60,
    tiles: (TILES[demoRole()] ?? []).map(([key, count, status, note]) => ({ key, role: demoRole(), count, status: status ?? 'ok', note: note ?? null, order: TILE_SEV[key]?.[0] ?? 90, severity: TILE_SEV[key]?.[1] ?? 'routine' })),
    alerts: [
      ...DEMO_BROADCASTS().filter((b) => !b.acknowledgedByMe).map((b) => ({ kind: 'emergency_code', severity: 'emergency', refType: 'emergency_code_broadcast', refId: b.id, facilityId: b.facilityId, at: b.raisedAt })),
      ...(demoRole() === 'clinician' ? [{ kind: 'critical_result_unacknowledged', severity: 'urgent', refType: 'lab_order', refId: 'l2', facilityId: 'FAC-DEMO-1', at: iso(12) }] : []),
    ] })],
  // emergency codes (synthetic, flag api.hospital_operations)
  [/emergency-codes\/broadcasts\/active$/, () => ({ items: DEMO_BROADCASTS() })],
  [/emergency-codes$/, () => ({ items: DEMO_CODES, nextCursor: null })],
  [/patients\/(p\d)\/banner$/, () => banner(lastPath.split('/').slice(-2)[0]!)],
  [/patients\/p2\/precautions$/, () => ({ items: [
    { id: 'pr1', patientId: 'p2', facilityId: 'FAC-DEMO-1', type: 'contact', note: 'Synthetic example', startedAt: iso(600), startedBy: 'demo', endedAt: null, endedBy: null, active: true, version: 1 },
    { id: 'pr0', patientId: 'p2', facilityId: 'FAC-DEMO-1', type: 'droplet', note: null, startedAt: iso(9000), startedBy: 'demo', endedAt: iso(6000), endedBy: 'demo', active: false, version: 2 },
  ] })],
  [/patients\/p\d\/precautions$/, () => ({ items: [] })],
  [/patient-lookup$/, () => ({ items: patients.map((p) => ({ patientId: p.id, facilityId: 'FAC-DEMO-1', fullName: p.fullName, ageYears: p.age, sex: p.gender, mrn: p.clinicNumber })), nextCursor: null })],
  [/health-id-tags$/, () => ({ items: [DEMO_TAG], nextCursor: null })],
  [/wristbands\/[^/]+$/, () => ({ wristband: { code: 'WB-DEMO-1', patientId: 'p1', facilityId: 'FAC-DEMO-1', issuedBy: 'demo', issuedAt: iso(500), active: true, revokedAt: null }, banner: banner('p1') })],
  [/lab-results\/[^/]+\/acknowledgements$/, () => ({ items: [] })],
  [/my-notifications/, () => ({ items: [
    { id: 'n1', facilityId: 'FAC-DEMO-1', category: 'result', messageKey: 'result.critical_available', refType: 'lab_order', refId: 'l2', createdAt: iso(12), readAt: null, version: 1 },
    { id: 'n2', facilityId: 'FAC-DEMO-1', category: 'medication', messageKey: 'medication.dose_overdue', refType: 'emar_administration', refId: 'm2', createdAt: iso(40), readAt: null, version: 1 },
    { id: 'n4', facilityId: 'FAC-DEMO-1', category: 'task', messageKey: 'referral.received', refType: 'referral', refId: 'r1', createdAt: iso(90), readAt: null, version: 1 },
    { id: 'n5', facilityId: 'FAC-DEMO-1', category: 'shift', messageKey: 'shift.reminder', refType: 'shift', refId: 'sh1', createdAt: iso(5), readAt: null, version: 1 },
    { id: 'n3', facilityId: 'FAC-DEMO-1', category: 'task', messageKey: 'task.assigned', refType: 'clinician_inbox_task', refId: 'i1', createdAt: iso(300), readAt: iso(200), version: 2 },
    { id: 'n6', facilityId: 'FAC-DEMO-1', category: 'shift', messageKey: 'shift.swap_approved', refType: 'shift_swap_request', refId: 'sw1', createdAt: iso(1500), readAt: iso(1400), version: 2 },
    { id: 'n7', facilityId: 'FAC-DEMO-1', category: 'shift', messageKey: 'time_off.approved', refType: 'time_off_request', refId: 'to1', createdAt: iso(2900), readAt: iso(2800), version: 2 },
  ].filter((x) => !(lastQuery.includes('unread=true') && x.readAt)), nextCursor: null, unread: 4 })],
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
    // server shape (TicketView): flattened by normTicket; triaged STAT in the doctor queue below, so it sorts first
    { ticket: { id: 't4', tokenLabel: 'A09', patientId: 'p4', servicePointCode: 'CONSULT-1', status: 'WAITING', checkedInAt: iso(55), version: 3 }, currentWaitMinutes: 9, targetMinutes: 30, targetState: 'WITHIN' },
  ], nextCursor: null })],
  [/patient-queue\/service-points$/, () => [
    { code: 'TRIAGE', nameEn: 'Triage (demo)', nameFr: 'Tri (démo)', active: true, version: 1, kind: 'triage' },
    { code: 'CONSULT-1', nameEn: 'Consultation room 1 (demo)', nameFr: 'Salle de consultation 1 (démo)', active: true, version: 1, kind: 'consultation' },
    { code: 'CONSULT-2', nameEn: 'Consultation room 2 (demo)', nameFr: 'Salle de consultation 2 (démo)', active: true, version: 1, kind: 'consultation' },
    { code: 'LAB', nameEn: 'Laboratory (demo)', nameFr: 'Laboratoire (démo)', active: true, version: 1, kind: 'laboratory' },
  ]],
  // doctor queue: created by the server when a pre-consult is saved (priority from the stored acuity); synthetic
  [/queues\/doctor$/, () => ({ items: [
    { id: 'wd1', queue: 'doctor', patientId: 'p2', patientName: 'Jean Exemple', refType: 'preconsult', refId: 'pc2', title: 'Consultation: triage completed', priority: 'urgent', status: 'open', createdAt: iso(20), version: 1, detail: { acuity: 'urgent' } },
    { id: 'wd2', queue: 'doctor', patientId: 'p4', patientName: 'Esther Fictive', refType: 'preconsult', refId: 'pc4', title: 'Consultation: triage completed', priority: 'stat', status: 'open', createdAt: iso(9), version: 1, detail: { acuity: 'emergency' } },
    { id: 'wd3', queue: 'doctor', patientId: 'p5', patientName: 'Paul Modèle', refType: 'preconsult', refId: 'pc5', title: 'Consultation: triage completed', priority: 'routine', status: 'open', createdAt: iso(45), version: 1 },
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
  [/platform\/workspace$/, () => resolveWorkspace('FAC-DEMO-1', demoType, demoRole().split(','))],
  [/my-facilities$/, () => ({ items: [{ facilityId: 'FAC-DEMO-1', name: 'Demo District Hospital', publicCode: 'HOS-CM-D3M0K1' }, { facilityId: 'FAC-DEMO-2', name: 'Demo Health Centre', publicCode: 'CLI-CM-D3M0K2' }] })],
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

/** UI audit only (build-time demo): modules answered as switched off, from `?demoOff=a,b` (read once at load). */
const DEMO_OFF: ReadonlySet<string> = (() => {
  if (!DEMO) return new Set<string>();
  try { const m = /demoOff=([a-z_,]+)/.exec((globalThis as { location?: { search?: string } }).location?.search ?? ''); return new Set((m?.[1] ?? '').split(',').filter(Boolean)); } catch { return new Set<string>(); }
})();
/** Synthetic NFC card token (demo signature, verifies nowhere). */
export const DEMO_NFC_TOKEN = 'v1.AAAAAAAAAAAAAAAAAAAAAA.demo.AAAAAAAAAAAAAAAAAAAAAA';
const DEMO_TAG = { id: 'tag-demo-1', patientId: 'p1', facilityId: 'FAC-DEMO-1', keyId: 'demo', issuedBy: 'demo', issuedAt: iso(900), expiresAt: null, active: true, revokedAt: null, revokedBy: null, revokeReason: null, version: 1 };
function demoNfcResolution() { return { outcome: 'local', tag: DEMO_TAG, banner: banner('p1'), network: null }; }

let lastPath = '';
let lastQuery = '';
export const demoFetch: typeof fetch = async (input, init) => {
  const url = typeof input === 'string' ? input : input instanceof URL ? input.href : (input as Request).url;
  const path = url.split('?')[0]!;
  lastPath = path;
  lastQuery = url.split('?')[1] ?? '';
  await new Promise((r) => setTimeout(r, 150));
  // UI audit: `?demoOff=workforce,secure_comms` answers those modules exactly as a clinic with the switch off does
  const apiPath = path.replace(/^[a-z]+:\/\/[^/]+/i, '');
  if (/\/platform\/api-flags$/.test(apiPath)) {
    const flags: Record<string, boolean> = {};
    for (const m of ['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'revenue_cycle', 'hospital_operations', 'governance', 'patient_engagement', 'workforce', 'mobile_practitioner', 'secure_comms', 'emar', 'clinician_inbox']) flags[m] = !DEMO_OFF.has(m);
    return new Response(JSON.stringify({ flags }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }
  const offModule = DEMO_OFF.size ? moduleOfPath(apiPath) : null;
  if (offModule && DEMO_OFF.has(offModule)) {
    return new Response(JSON.stringify({ type: 'https://opeshealth.example/problems/not-found', title: 'NOT_FOUND', status: 404, detail: 'module API not enabled for this tenant' }),
      { status: 404, headers: { 'Content-Type': 'application/problem+json' } });
  }
  if (init?.method === 'DELETE') return new Response(null, { status: 204 });
  if (init?.method === 'POST' && /\/auth\/native\//.test(path)) return demoNativeAuth(path, init.body);
  if (init?.method && init.method !== 'GET') {
    // NFC health ID card (synthetic): a tap resolves to the demo patient p1; writing returns a synthetic token (never a real key)
    if (/health-id-tags\/resolve$/.test(path)) return new Response(JSON.stringify(demoNfcResolution()), { status: 200, headers: { 'Content-Type': 'application/json' } });
    const ackEm = /emergency-codes\/broadcasts\/([^/]+)\/acknowledgements$/.exec(path);
    if (ackEm) demoAcked.add(ackEm[1]!);
    const raiseEm = /emergency-codes\/([^/]+)\/broadcasts$/.exec(path);
    const body = ackEm ? DEMO_BROADCASTS().find((b) => b.id === ackEm[1]) ?? DEMO_BROADCASTS()[0]
      : raiseEm ? { ...demoBroadcast('eb-demo-new', Math.max(0, DEMO_CODES.findIndex((c) => c.id === raiseEm[1])), 0, String((JSON.parse(String(init.body ?? '{}')) as { locationText?: string }).locationText ?? '')), raisedBy: 'demo-user', acknowledgements: 1, acknowledgedByMe: true }
      : /health-id-tags$/.test(path) ? { tag: { ...DEMO_TAG, issuedAt: iso(0) }, ndef: { uri: null, externalType: 'opeshealth.net:hid', token: DEMO_NFC_TOKEN } }
      : /\/pairings\/claim$/.test(path) ? { pairingId: '0b6f1c1e-0000-4000-8000-00000000d003', expiresAt: iso(-2), choices: [27, 64, 81],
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
      : /my-achievements\/shares$/.test(path) ? demoShare
      : /acknowledgements$/.test(path) ? { id: 'ack1', labOrderId: 'l2', orderVersion: 3, facilityId: 'FAC-DEMO-1', patientId: 'p1', acknowledgedBy: 'demo-user', acknowledgedAt: iso(0), note: null }
      : { id: 'demo', status: 'ok' };
    return new Response(JSON.stringify(body), { status: 201, headers: { 'Content-Type': 'application/json' } });
  }
  const hit = routes.find(([re]) => re.test(path));
  if (!hit) return new Response(JSON.stringify({ title: 'Not Found', status: 404 }), { status: 404, headers: { 'Content-Type': 'application/problem+json' } });
  return new Response(JSON.stringify(hit[1]()), { status: 200, headers: { 'Content-Type': 'application/json' } });
};

/** Synthetic native sign-in broker (screenshots / UI audit): any password works except "wrong" ("enroll" = first-time 2FA set-up); any 6-digit code except 000000. */
function demoNativeAuth(path: string, raw: unknown): Response {
  const body = (() => { try { return JSON.parse(String(raw ?? '{}')) as Record<string, unknown>; } catch { return {}; } })();
  const json = (o: unknown, status = 200) => new Response(JSON.stringify(o), { status, headers: { 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json' } });
  const problem = (code: string, status: number) => json({ type: 'about:blank', title: 'Sign-in failed', status, code }, status);
  if (path.endsWith('/start')) return json({ flowId: 'demo-flow', methods: ['password', 'passkey'], expiresIn: 300 });
  if (path.endsWith('/password')) {
    if (body.password === 'wrong') return problem('invalid_credentials', 401);
    if (body.password === 'enroll') return json({ next: 'otp_enroll', flowId: 'demo-flow', enrollment: { secret: 'JBSWY3DPEHPK3PXPDEMO', otpauthUri: 'otpauth://totp/Medicabria:demo?secret=JBSWY3DPEHPK3PXPDEMO&issuer=Medicabria', digits: 6, period: 30, algorithm: 'SHA1' } });
    return json({ next: 'otp', flowId: 'demo-flow' });
  }
  if (path.endsWith('/otp')) return body.code === '000000' ? problem('invalid_otp', 401) : json({ next: 'code', code: 'demo-code', expiresIn: 60 });
  if (path.endsWith('/passkey/options')) return json({ flowId: 'demo-flow', expiresIn: 300, publicKey: { challenge: 'ZGVtbw', rpId: 'medicabria.com', timeout: 60000, userVerification: 'required', allowCredentials: [] } });
  if (path.endsWith('/token') || path.endsWith('/refresh')) {
    const t = demoTokens();
    return json({ accessToken: t.accessToken, refreshToken: t.refreshToken, tokenType: 'Bearer', expiresIn: 300, refreshExpiresIn: 1800, idToken: null });
  }
  if (path.endsWith('/logout')) return new Response(null, { status: 204 });
  return problem('invalid_credentials', 401);
}

/** Screenshots / UI audit: `?demoLogin=otp|enroll` walks the native sign-in to that step with synthetic credentials (read once at load). */
export const DEMO_LOGIN_STEP: 'otp' | 'enroll' | null = (() => {
  if (!DEMO) return null;
  try { const m = /demoLogin=(otp|enroll)/.exec((globalThis as { location?: { search?: string } }).location?.search ?? ''); return (m?.[1] as 'otp' | 'enroll' | undefined) ?? null; } catch { return null; }
})();

/** fetch for the whole app: while a demo is active every request is answered on-device by demoFetch and never reaches `real`. */
export function demoAwareFetch(real: typeof fetch): typeof fetch {
  return (...a) => (isDemo() ? demoFetch(...a) : real(...a));
}

/** Demo refresh tokens never reach a real token endpoint (a demo left over after an app kill simply ends). */
export function demoAwareTokens(real: TokenEndpoint): TokenEndpoint {
  return {
    refresh: async (rt) => {
      if (isDemoRefreshToken(rt)) { if (isDemo()) return demoTokens(); throw new Error('demo session ended'); }
      return real.refresh(rt);
    },
    revoke: async (rt) => { if (isDemoRefreshToken(rt) || isDemo()) return; await real.revoke(rt); },
  };
}
