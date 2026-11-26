/**
 * Client mirror of the server workspace catalogue (V60703, platform.workspace_*), used ONLY by demo mode (no server) and tests. In a real session the
 * server's resolved workspace is used as-is. Keep in step with the migration seed.
 */
import type { AppRole, ScreenId, WorkQueue } from '../auth/roles';
import type { FacilityType, Workspace } from './types';

export const OPTIONAL_SERVICES = ['consultation', 'triage', 'emergency', 'pharmacy_dispensing', 'laboratory', 'imaging', 'inpatient', 'theatre', 'maternity',
  'immunisation', 'care_plans', 'telehealth', 'community_outreach'] as const;
export const COMMON_SERVICES = ['patient_directory', 'staff_hr', 'billing', 'health_chats', 'settings', 'reports', 'notifications', 'profile'];

export const TYPE_DEFAULTS: Record<FacilityType, string[]> = {
  hospital: [...OPTIONAL_SERVICES],
  health_centre: ['consultation', 'triage', 'pharmacy_dispensing', 'laboratory', 'maternity', 'immunisation', 'care_plans', 'community_outreach'],
  clinic: ['consultation', 'triage', 'laboratory', 'care_plans', 'telehealth'],
  pharmacy: ['pharmacy_dispensing'],
  laboratory: ['laboratory'],
  imaging_centre: ['imaging'],
  diagnostic_centre: ['laboratory', 'imaging'],
};

type Item = [key: string, services: string[], roles: string[]];
const S: Item[] = [
  ['dashboard', [], []], ['roleDashboard', [], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'ward_nurse']],
  ['patients', [], ['saas_admin', 'admin', 'clinician']], ['patientRegister', [], ['admin', 'clinician']], ['patientDetail', [], ['saas_admin', 'admin', 'clinician']],
  ['patientLookup', [], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'ward_nurse']],
  ['patientBanner', [], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'ward_nurse']],
  ['worklist', [], ['saas_admin', 'admin', 'clinician', 'triage_nurse', 'pharmacist', 'pharmacy_assistant', 'cashier', 'lab_technician', 'radiographer']],
  ['notifications', [], ['admin']], ['myNotifications', [], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'pharmacy_assistant', 'cashier', 'lab_technician', 'radiographer', 'ward_nurse']],
  ['pushDevices', [], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'pharmacy_assistant', 'lab_technician', 'cashier', 'radiographer', 'ward_nurse']],
  ['verifyDocument', [], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'pharmacy_assistant', 'cashier', 'lab_technician', 'radiographer', 'ward_nurse']],
  ['billing', [], ['saas_admin', 'admin', 'cashier', 'accountant']],   // V60714: clinician removed
  ['queue', ['consultation', 'triage', 'emergency'], ['admin', 'clinician', 'triage_nurse']], ['triage', ['triage', 'emergency'], ['clinician', 'triage_nurse']],
  ['encounter', ['consultation', 'emergency', 'inpatient'], ['saas_admin', 'admin', 'clinician']], ['inbox', ['consultation', 'inpatient', 'emergency'], ['admin', 'clinician']],
  ['resultAck', ['consultation', 'inpatient', 'emergency'], ['clinician']], ['progressNotes', ['consultation', 'inpatient', 'emergency'], ['clinician', 'triage_nurse', 'ward_nurse']],
  ['progressNoteWrite', ['consultation', 'inpatient', 'emergency'], ['clinician']], ['precautionWrite', ['consultation', 'triage', 'inpatient', 'emergency'], ['clinician', 'triage_nurse', 'ward_nurse']],
  ['handover', ['inpatient', 'emergency', 'maternity'], ['clinician', 'triage_nurse', 'ward_nurse']], ['emar', ['inpatient'], ['admin', 'clinician', 'triage_nurse', 'ward_nurse']],
  ['wristbandIssue', ['inpatient', 'emergency', 'maternity'], ['admin', 'clinician', 'triage_nurse', 'ward_nurse']],
  ['wristbandScan', ['inpatient', 'emergency', 'maternity', 'laboratory'], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'ward_nurse']],
  ['labWorklist', ['laboratory'], ['saas_admin', 'admin', 'clinician', 'lab_technician']], ['pharmacyQueue', ['pharmacy_dispensing'], ['admin', 'clinician', 'pharmacist', 'pharmacy_assistant']],
];
/** Screen ids the workspace catalogue knows (mirrors V60703); any other screen is role-only. */
export const CATALOGUE_SCREENS: ReadonlySet<string> = new Set(S.map(([k]) => k));
const Q: Item[] = [
  ['triage', ['triage', 'emergency'], ['triage_nurse', 'admin']], ['doctor', ['consultation', 'emergency', 'inpatient'], ['clinician', 'admin']],
  ['pharmacy', ['pharmacy_dispensing'], ['pharmacist', 'pharmacy_assistant', 'admin']], ['lab', ['laboratory'], ['lab_technician', 'admin']],
  ['imaging', ['imaging'], ['radiographer', 'admin']], ['admission', ['inpatient'], ['triage_nurse', 'admin']], ['cashier', [], ['cashier', 'admin']],
];
const H: Item[] = [
  ['s_criticalResults', ['consultation', 'inpatient', 'emergency'], ['clinician', 'admin']], ['s_deteriorating', ['triage', 'inpatient', 'emergency'], ['clinician']],
  ['s_myPatients', ['consultation', 'inpatient', 'emergency'], ['clinician']], ['s_urgentChats', [], ['clinician']], ['s_todayClinic', ['consultation'], ['clinician']],
  ['s_toSign', ['consultation', 'inpatient', 'emergency'], ['clinician']], ['s_handover', ['inpatient', 'emergency', 'maternity'], ['clinician', 'ward_nurse']],
  ['s_queueAcuity', ['triage', 'emergency', 'consultation'], ['triage_nurse']], ['s_breaches', ['triage', 'emergency'], ['triage_nurse']],
  ['s_redFlags', ['triage', 'emergency', 'inpatient'], ['triage_nurse']], ['s_vitalsDue', ['triage', 'inpatient'], ['triage_nurse']],
  ['s_dosesOverdue', ['inpatient'], ['triage_nurse']], ['s_dosesDue', ['inpatient'], ['triage_nurse']],
  // V60714 (feat/rbac-tightening): the ward nurse's home
  ['s_wardPatients', ['inpatient'], ['ward_nurse']], ['s_news2Due', ['inpatient'], ['ward_nurse']], ['s_highAlertMeds', ['inpatient'], ['ward_nurse']], ['s_wardTasks', [], ['ward_nurse']],
  ['s_verifyStat', ['pharmacy_dispensing'], ['pharmacist']], ['s_dispense', ['pharmacy_dispensing'], ['pharmacist', 'pharmacy_assistant']],
  ['s_counterSales', ['pharmacy_dispensing'], ['pharmacy_assistant']],
  ['s_criticalToPhone', ['laboratory'], ['lab_technician']], ['s_statSamples', ['laboratory'], ['lab_technician']], ['s_collect', ['laboratory'], ['lab_technician']],
  ['s_inProgress', ['laboratory'], ['lab_technician']], ['s_toRelease', ['laboratory'], ['lab_technician']], ['s_urgentStudies', ['imaging'], ['radiographer']],
  ['s_pendingPayments', [], ['cashier']], ['s_operational', [], ['admin']], ['s_approvals', [], ['admin']],
];
const A: Item[] = [
  ['qa_shifts', [], []], ['qa_handovers', ['inpatient', 'emergency', 'maternity'], ['clinician', 'triage_nurse', 'ward_nurse']], ['qa_register', [], ['admin', 'clinician']],
  ['qa_scan', ['inpatient', 'emergency', 'maternity', 'laboratory'], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'ward_nurse']],
  ['qa_verify', [], ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'pharmacy_assistant', 'cashier', 'lab_technician', 'radiographer', 'ward_nurse']],
  ['qa_pharmacy', ['pharmacy_dispensing'], ['admin', 'pharmacist', 'pharmacy_assistant']], ['qa_lab', ['laboratory'], ['admin', 'clinician', 'lab_technician']],
];
const WARD_ORDER = ['s_wardPatients', 's_news2Due', 's_highAlertMeds', 's_handover', 's_wardTasks'];
const HOME_ORDER: Partial<Record<FacilityType, Partial<Record<string, string[]>>>> = {
  hospital: { ward_nurse: WARD_ORDER }, health_centre: { ward_nurse: WARD_ORDER },
  clinic: { clinician: ['s_criticalResults', 's_todayClinic', 's_toSign', 's_myPatients', 's_urgentChats'], ward_nurse: WARD_ORDER },
  pharmacy: { pharmacist: ['s_dispense', 's_verifyStat'] },
};
const PRIORITY = ['clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'pharmacy_assistant', 'lab_technician', 'radiographer', 'cashier', 'admin', 'accountant', 'hr_payroll', 'saas_admin', 'research_officer'];

/** Same evaluation as the server (Workspaces.resolve), for the demo. */
export function resolveWorkspace(facilityId: string, type: FacilityType, roles: readonly string[], services: readonly string[] = TYPE_DEFAULTS[type]): Workspace {
  const on = new Set([...COMMON_SERVICES, ...services]);
  const rs = PRIORITY.filter((r) => roles.includes(r));
  const pick = (items: Item[]) => items.filter(([, sv, rl]) => (sv.length === 0 || sv.some((x) => on.has(x))) && (rl.length === 0 ? rs.length > 0 : rl.some((x) => roles.includes(x)))).map(([k]) => k);
  const screens = pick(S) as ScreenId[];
  let home = pick(H);
  const order = rs[0] ? HOME_ORDER[type]?.[rs[0]] : undefined;
  if (order) home = [...home].sort((a, b) => (order.indexOf(a) < 0 ? 1000 : order.indexOf(a)) - (order.indexOf(b) < 0 ? 1000 : order.indexOf(b)));
  const tabs = ['home'];
  if (screens.includes('patients') || screens.includes('patientLookup')) tabs.push('patients');
  if (screens.some((x) => ['queue', 'emar', 'labWorklist', 'pharmacyQueue', 'worklist'].includes(x))) tabs.push('tasks');
  if (screens.includes('inbox')) tabs.push('inbox');
  tabs.push('more');
  return {
    facilityId, facilityType: type, services: OPTIONAL_SERVICES.filter((x) => services.includes(x)), commonServices: COMMON_SERVICES, roles: rs, modules: [],
    web: { screens: [], landing: null }, mobile: { tabs, screens, queues: pick(Q) as WorkQueue[] },
    home: home.map((id) => ({ id })), quickActions: pick(A).map((id) => ({ id })), catalogueVersion: 1,
  };
}
export type { AppRole };
