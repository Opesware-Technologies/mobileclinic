/**
 * Keycloak realm roles -> app experience and screens. Mirrors the web navigation (src/navigation/roles.ts, tabs.ts)
 * and the server role sets (src/test/resources/authz/expected-roles.json). The SERVER stays the authority: a screen
 * shown here can still answer 403, which the app renders as "not authorised".
 */
import { queueInWorkspace, screenInWorkspace } from '../workspace/logic';
import type { Workspace } from '../workspace/types';
import { featureOn, type Feature } from '../api/capabilities';

export type AppRole =
  | 'platform_admin' | 'saas_admin' | 'admin' | 'clinician' | 'triage_nurse' | 'pharmacist' | 'lab_technician'
  | 'radiographer' | 'cashier' | 'accountant' | 'hr_payroll' | 'research_officer' | 'fhir_partner' | 'patient' | 'pharmacy_assistant' | 'ward_nurse';

export const ALL_ROLES: AppRole[] = [
  'platform_admin', 'saas_admin', 'admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician',
  'radiographer', 'cashier', 'accountant', 'hr_payroll', 'research_officer', 'fhir_partner', 'patient', 'pharmacy_assistant',
];

export const ROLE_LABELS: Record<AppRole, { en: string; fr: string }> = {
  platform_admin: { en: 'Platform administrator', fr: 'Administrateur plateforme' },
  saas_admin: { en: 'SaaS administrator', fr: 'Administrateur SaaS' },
  admin: { en: 'Facility administrator', fr: 'Administrateur de l’établissement' },
  clinician: { en: 'Doctor', fr: 'Médecin' },
  triage_nurse: { en: 'Nurse', fr: 'Infirmier(ère)' },
  ward_nurse: { en: 'Ward nurse', fr: 'Infirmier(ère) de salle' },
  pharmacist: { en: 'Pharmacist', fr: 'Pharmacien(ne)' },
  lab_technician: { en: 'Laboratory technician', fr: 'Technicien(ne) de laboratoire' },
  radiographer: { en: 'Radiographer', fr: 'Manipulateur(trice) radio' },
  cashier: { en: 'Cashier', fr: 'Caissier(ère)' },
  accountant: { en: 'Accountant', fr: 'Comptable' },
  hr_payroll: { en: 'HR & payroll', fr: 'RH et paie' },
  research_officer: { en: 'Research officer', fr: 'Chargé(e) de recherche' },
  fhir_partner: { en: 'Integration partner', fr: 'Partenaire d’intégration' },
  patient: { en: 'Patient', fr: 'Patient' },
  pharmacy_assistant: { en: 'Pharmacy assistant', fr: 'Aide en pharmacie' },
};

/** Maps raw realm role names to known roles, in priority order; unknown names are dropped. */
export function mapServerRoles(raw: readonly string[]): AppRole[] {
  const set = new Set(raw.map((r) => r.trim().toLowerCase()));
  return ALL_ROLES.filter((r) => set.has(r));
}

/** Roles read from an access-token payload (realm_access.roles, as Keycloak issues them). */
export function rolesFromClaims(claims: Record<string, unknown>): AppRole[] {
  const ra = claims.realm_access as { roles?: unknown } | undefined;
  const list = Array.isArray(ra?.roles) ? (ra!.roles as unknown[]).filter((x): x is string => typeof x === 'string') : [];
  return mapServerRoles(list);
}

export type Experience = 'practitioner' | 'patient' | 'unsupported';

/** Roles that get the practitioner experience on mobile. Back-office-only roles (accountant, hr, research, partner) use the web. */
export const PRACTITIONER_ROLES: AppRole[] = [
  'platform_admin', 'saas_admin', 'admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier', 'pharmacy_assistant',
];

/** Staff roles win over patient: a staff member who is also a patient sees the practitioner app. */
export function experienceFor(roles: readonly AppRole[]): Experience {
  if (roles.some((r) => PRACTITIONER_ROLES.includes(r))) return 'practitioner';
  if (roles.includes('patient')) return 'patient';
  return 'unsupported';
}

export function primaryRole(roles: readonly AppRole[]): AppRole | null {
  return ALL_ROLES.find((r) => roles.includes(r)) ?? null;
}

export type ScreenId =
  | 'dashboard' | 'patients' | 'patientRegister' | 'patientDetail' | 'queue' | 'triage' | 'encounter' | 'emar'
  | 'labWorklist' | 'pharmacyQueue' | 'worklist' | 'inbox' | 'notifications' | 'verifyDocument'
  | 'patientLookup' | 'patientBanner' | 'wristbandIssue' | 'wristbandScan' | 'resultAck' | 'roleDashboard' | 'myNotifications' | 'pushDevices' | 'billing' | 'precautionWrite'
  | 'handover' | 'progressNotes' | 'progressNoteWrite' | 'handoff' | 'emergencyCodes' | 'achievements' | 'nfcTap' | 'nfcWrite';

/** Roles allowed per practitioner screen (server role sets of the endpoints each screen calls). */
export const SCREEN_ROLES: Record<ScreenId, AppRole[]> = {
  dashboard: PRACTITIONER_ROLES,
  // GET /patient-access/patients
  patients: ['saas_admin', 'admin', 'clinician'],
  // POST /patient-access/patients
  patientRegister: ['admin', 'clinician'],
  // GET /patient-access/patients/{id}
  patientDetail: ['saas_admin', 'admin', 'clinician'],
  // GET /outpatient-clinical/patient-queue/tickets
  queue: ['admin', 'clinician', 'triage_nurse'],
  // POST /outpatient-clinical/nursing/preconsults
  triage: ['clinician', 'triage_nurse'],
  // GET /outpatient-clinical/encounters/{id}
  encounter: ['saas_admin', 'admin', 'clinician'],
  // GET /orders-medication/emar/administrations
  emar: ['admin', 'clinician', 'triage_nurse', 'ward_nurse'],
  // GET /diagnostics/lab-orders
  labWorklist: ['saas_admin', 'admin', 'clinician', 'lab_technician'],
  // GET /hospital-operations/queues/pharmacy (dispense: pharmacist only)
  pharmacyQueue: ['admin', 'clinician', 'pharmacist', 'pharmacy_assistant'],
  // GET /hospital-operations/queues/{queue}
  worklist: ['saas_admin', 'admin', 'clinician', 'triage_nurse', 'pharmacist', 'pharmacy_assistant', 'cashier', 'lab_technician', 'radiographer'],
  // GET /outpatient-clinical/clinician-inbox-tasks
  inbox: ['admin', 'clinician'],
  // GET /patient-engagement/notifications
  notifications: ['admin'],
  // POST /document-verification/verifications
  verifyDocument: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'pharmacy_assistant', 'cashier', 'lab_technician', 'radiographer'],
  // mobile practitioner backend (api.mobile_practitioner)
  // GET /patient-access/patient-lookup
  patientLookup: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician', 'radiographer'],
  // GET /patient-access/patients/{id}/banner and GET /wristbands/{code}
  patientBanner: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician'],
  wristbandScan: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician'],
  // POST /patient-access/patients/{id}/wristbands
  wristbandIssue: ['admin', 'clinician', 'triage_nurse', 'ward_nurse'],
  // POST /patient-access/health-id-tags/resolve (NFC card tap)
  nfcTap: ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician'],
  // POST /patient-access/health-id-tags (write an NFC card)
  nfcWrite: ['admin', 'clinician', 'triage_nurse'],
  // POST /outpatient-clinical/lab-results/{id}/acknowledgements
  resultAck: ['clinician'],
  // GET /outpatient-clinical/practitioner-dashboard
  roleDashboard: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician'],
  // GET /platform/my-notifications
  myNotifications: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'pharmacy_assistant', 'cashier', 'lab_technician', 'radiographer'],
  // PUT /platform/push-devices/{id}
  pushDevices: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'pharmacy_assistant', 'lab_technician', 'cashier', 'radiographer'],
  // GET /hospital-operations/emergency-codes (+ broadcasts/active, acknowledgements); raising is limited per code to its triggerRoles
  emergencyCodes: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier'],
  // POST /patient-access/patients/{id}/precautions and /end
  precautionWrite: ['clinician', 'triage_nurse', 'ward_nurse'],
  // GET /revenue-cycle/invoices
  // feat/rbac-tightening: clinician no longer reads invoices/payments
  billing: ['saas_admin', 'admin', 'cashier', 'accountant'],
  // GET|POST /outpatient-clinical/handovers, POST /handovers/{id}/acknowledge (shift handover, SBAR)
  handover: ['clinician', 'triage_nurse', 'ward_nurse'],
  // GET /outpatient-clinical/patients/{id}/progress-notes
  progressNotes: ['clinician', 'triage_nurse', 'ward_nurse'],
  // POST /outpatient-clinical/progress-notes and /{id}/sign
  progressNoteWrite: ['clinician'],
  // /platform/handoff/* (pair with a PC, linked devices, transfers); drafts + lease are clinician only (progressNoteWrite)
  handoff: ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer'],
  // GET /workforce/my-achievements (self only, every staff role)
  achievements: ['admin', 'clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier', 'accountant', 'hr_payroll'],
};

/**
 * Server feature (module switch) each screen needs. A switched-off module answers 404 for the whole feature, so the
 * screen is hidden from menus, tabs and tiles instead of being shown as an error (see src/api/capabilities.ts).
 */
export const SCREEN_FEATURE: Record<ScreenId, Feature | null> = {
  dashboard: null, verifyDocument: null,
  // registration (POST /patient-access/registrations, PatientDetailsController) is gated by api.mobile_practitioner, not api.patient_access
  patients: 'patients', patientRegister: 'practitioner', patientDetail: 'patients',
  queue: 'queue', triage: 'queue', encounter: 'encounters', emar: 'emar', labWorklist: 'lab', pharmacyQueue: 'worklist',
  worklist: 'worklist', inbox: 'inbox', notifications: 'staffNotifications', billing: 'billing',
  patientLookup: 'practitioner', patientBanner: 'practitioner', wristbandIssue: 'practitioner', wristbandScan: 'practitioner',
  resultAck: 'practitioner', roleDashboard: 'practitioner', myNotifications: 'practitioner', pushDevices: 'practitioner',
  precautionWrite: 'practitioner', handover: 'practitioner', progressNotes: 'practitioner', progressNoteWrite: 'practitioner',
  achievements: 'practitioner',
  // NFC health ID cards: HealthIdTagsController is gated by api.mobile_practitioner
  nfcTap: 'practitioner', nfcWrite: 'practitioner',
  // handoff (pair with a PC, linked devices, transfers): HandoffController is gated by api.mobile_practitioner
  handoff: 'practitioner',
  // emergency codes (#354): the screens detect a missing module themselves (useActiveBroadcasts().off)
  emergencyCodes: null,
};

/** Role check only (pure): the user's role may use this screen. */
export function roleAllows(roles: readonly AppRole[], screen: ScreenId): boolean {
  return SCREEN_ROLES[screen].some((r) => roles.includes(r));
}

/** The screen's server feature is on (or not known to be off) for this clinic. */
export function screenFeatureOn(screen: ScreenId): boolean {
  const f = SCREEN_FEATURE[screen];
  return f === null || featureOn(f);
}

/** Role allows the screen AND its server feature is switched on: the single gate for menus, tabs, tiles and queries. */
export function canOpen(roles: readonly AppRole[], screen: ScreenId): boolean {
  return roleAllows(roles, screen) && screenFeatureOn(screen);
}

/** canOpen AND shown by the facility's workspace (null/undefined workspace = role-only, e.g. the endpoint answered 404). Hides only: deep links still use canOpen. */
export function canSee(roles: readonly AppRole[], screen: ScreenId, ws?: Workspace | null): boolean {
  return canOpen(roles, screen) && screenInWorkspace(ws, screen);
}

export type WorkQueue = 'triage' | 'doctor' | 'pharmacy' | 'lab' | 'imaging' | 'admission' | 'cashier';

/** The work queue a role works from (mirrors the web desks in src/navigation/tabs.ts). */
export function workQueuesFor(roles: readonly AppRole[], ws?: Workspace | null): WorkQueue[] {
  return roleQueues(roles).filter((q) => queueInWorkspace(ws, q));
}
function roleQueues(roles: readonly AppRole[]): WorkQueue[] {
  const out: WorkQueue[] = [];
  const add = (q: WorkQueue) => { if (!out.includes(q)) out.push(q); };
  if (roles.includes('triage_nurse')) { add('triage'); add('admission'); }
  if (roles.includes('clinician')) add('doctor');
  if (roles.includes('pharmacist') || roles.includes('pharmacy_assistant')) add('pharmacy');
  if (roles.includes('lab_technician')) add('lab');
  if (roles.includes('radiographer')) add('imaging');
  if (roles.includes('cashier')) add('cashier');
  if (roles.includes('admin')) (['triage', 'doctor', 'pharmacy', 'lab', 'imaging', 'admission', 'cashier'] as WorkQueue[]).forEach(add);
  return out;
}

/** Bottom tabs of the practitioner app, by role (dashboard and "more" are always present). */
/** Design plan: at most 5 tabs, Home · Patients · Tasks · Inbox · Me. The patient queue lives under Tasks (and Home). */
export type StaffTab = 'home' | 'patients' | 'tasks' | 'inbox' | 'more';
export function staffTabsFor(roles: readonly AppRole[], ws?: Workspace | null): StaffTab[] {
  const can = (x: ScreenId) => canSee(roles, x, ws);
  const tabs: StaffTab[] = ['home'];
  if (can('patients') || can('patientLookup')) tabs.push('patients');
  if (can('queue') || can('emar') || can('labWorklist') || can('pharmacyQueue') || can('worklist')) tabs.push('tasks');
  // notifications open from the header bell (single entry point); the Inbox tab holds clinical tasks to sign
  if (can('inbox')) tabs.push('inbox');
  tabs.push('more');
  return tabs;
}
