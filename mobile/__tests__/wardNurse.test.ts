/** feat/rbac-tightening: ward_nurse (ward work, never the triage queue): role mapping, screens, ward home order, demo picker, EN/FR. */
import { canOpen, experienceFor, mapServerRoles, ROLE_LABELS, staffTabsFor, workQueuesFor } from '../src/auth/roles';
import { DEMO_ROLES } from '../src/demo/demo';
import { homeRole, PLAN, resolveSections } from '../src/home/plan';
import { homeEn, homeFr } from '../src/home/strings';
import { resolveWorkspace } from '../src/workspace/catalogue';
import { orderHome } from '../src/workspace/logic';

const ok = (key: string, count: number) => ({ key, count, status: 'ok' });

describe('ward_nurse', () => {
  it('is a known practitioner role with EN/FR labels', () => {
    expect(mapServerRoles(['ward_nurse', 'offline_access'])).toEqual(['ward_nurse']);
    expect(experienceFor(['ward_nurse'])).toBe('practitioner');
    expect(ROLE_LABELS.ward_nurse).toEqual({ en: 'Ward nurse', fr: 'Infirmier(ère) de salle' });
  });
  it('opens the ward screens of the nurse, not the triage queue', () => {
    for (const s of ['emar', 'handover', 'progressNotes', 'precautionWrite', 'wristbandIssue', 'wristbandScan', 'patientBanner', 'patientLookup', 'roleDashboard', 'myNotifications'] as const)
      expect(canOpen(['ward_nurse'], s)).toBe(true);
    for (const s of ['queue', 'triage', 'worklist', 'billing', 'encounter'] as const) expect(canOpen(['ward_nurse'], s)).toBe(false);
    expect(workQueuesFor(['ward_nurse'])).toEqual([]);
    expect(staffTabsFor(['ward_nurse'])).toEqual(['home', 'patients', 'tasks', 'more']);
    expect(canOpen(['triage_nurse'], 'queue')).toBe(true);   // triage_nurse keeps triage
  });
  it('maps to the ward-nurse home order (due/overdue doses, NEWS2, high-alert, handover, tasks)', () => {
    expect(homeRole(['ward_nurse'])).toBe('ward_nurse');
    expect(homeRole(['triage_nurse', 'ward_nurse'])).toBe('triage_nurse');
    expect(PLAN.ward_nurse.map((s) => s.id)).toEqual(['s_wardPatients', 's_news2Due', 's_highAlertMeds', 's_handover', 's_wardTasks']);
    const w = resolveWorkspace('F1', 'hospital', ['ward_nurse']);
    expect(w.home.map((h) => h.id)).toEqual(['s_wardPatients', 's_news2Due', 's_highAlertMeds', 's_handover', 's_wardTasks']);
    expect(orderHome(PLAN.ward_nurse, w).map((s) => s.id)).toEqual(PLAN.ward_nurse.map((s) => s.id));
    expect(w.mobile.screens).toEqual(expect.arrayContaining(['emar', 'handover', 'wristbandScan']));
    expect(w.mobile.screens).not.toContain('queue');
    expect(w.mobile.queues).toEqual([]);
    expect(resolveWorkspace('F1', 'pharmacy', ['ward_nurse']).home).toEqual([{ id: 's_wardTasks' }]);
  });
  it('counts due + overdue doses together and collapses sections without data', () => {
    const { shown, collapsed } = resolveSections(PLAN.ward_nurse, [ok('emar_doses_due', 2), ok('emar_doses_overdue', 1), { key: 'early_warning_alerts', count: null, status: 'not_available' }] as never, { handovers: 4 });
    expect(shown.map((s) => [s.id, s.count])).toEqual([['s_wardPatients', 3], ['s_handover', 4]]);
    expect(shown[0]!.severity).toBe('urgent');
    expect(collapsed.map((s) => s.id)).toEqual(['s_news2Due', 's_highAlertMeds', 's_wardTasks']);
    expect(resolveSections(PLAN.ward_nurse, undefined, { dosesDue: 5 }).shown[0]).toMatchObject({ id: 's_wardPatients', count: 5 });   // legacy (no dashboard)
  });
  it('is offered in the demo role picker and every home string has EN and FR', () => {
    expect(DEMO_ROLES).toContainEqual({ role: 'ward_nurse', en: 'Ward nurse', fr: 'Infirmier(ère) de salle' });
    for (const s of PLAN.ward_nurse) { expect(homeEn[s.id]).toBeTruthy(); expect(homeFr[s.id]).toBeTruthy(); expect(homeFr[s.id]).not.toBe(homeEn[s.id]); }
  });
});
