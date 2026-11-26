/** Role home: ordered sections per role, empty ones collapsed, server order/severity honoured, alert strip with fallback. */
import { alertRoute, alertStrip, homeEmptyState, homeRole, PLAN, resolveSections } from '../src/home/plan';
import { homeEn, homeFr } from '../src/home/strings';
import { staffTabsFor, type AppRole } from '../src/auth/roles';

const ok = (key: string, count: number, extra: object = {}) => ({ key, count, status: 'ok', ...extra });

describe('role home plan', () => {
  it('doctor order: critical results, deteriorating, my patients, chats, clinic, sign, handover', () => {
    expect(PLAN.clinician.map((s) => s.id)).toEqual(['s_criticalResults', 's_deteriorating', 's_myPatients', 's_urgentChats', 's_todayClinic', 's_toSign', 's_handover']);
  });
  it('each role has its sections; patient-facing roles map from roles', () => {
    expect(PLAN.triage_nurse[0]!.id).toBe('s_queueAcuity');
    expect(PLAN.pharmacist[0]!.id).toBe('s_verifyStat');
    expect(PLAN.lab_technician.map((s) => s.id)).toEqual(['s_criticalToPhone', 's_statSamples', 's_collect', 's_inProgress', 's_toRelease']);
    expect(PLAN.radiographer[0]!.id).toBe('s_urgentStudies');
    expect(PLAN.cashier[0]!.id).toBe('s_pendingPayments');
    expect(PLAN.admin.length).toBeGreaterThan(0);
    for (const r of ['clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier', 'admin'] as AppRole[]) expect(homeRole([r])).toBe(r);
  });
  it('collapses empty / unavailable sections and keeps the role order', () => {
    const { shown, collapsed } = resolveSections(PLAN.clinician, [ok('queue_waiting', 3), ok('critical_results_unacknowledged', 1), ok('inbox_unsigned_mine', 0), { key: 'early_warning_alerts', count: null, status: 'not_available' }], {});
    expect(shown.map((s) => s.id)).toEqual(['s_criticalResults', 's_todayClinic']);
    expect(shown[0]!.severity).toBe('emergency');
    expect(collapsed.map((s) => s.id)).toContain('s_toSign');
  });
  it('honours tile order and severity when the server sends them (feat/alerting)', () => {
    const { shown } = resolveSections(PLAN.clinician, [ok('queue_waiting', 3, { order: 1, severity: 'urgent' }), ok('critical_results_unacknowledged', 1, { order: 2 })], {});
    expect(shown.map((s) => s.id)).toEqual(['s_todayClinic', 's_criticalResults']);
    expect(shown[0]!.severity).toBe('urgent');
  });
  it('falls back to legacy counts without a dashboard', () => {
    expect(resolveSections(PLAN.cashier, undefined, { invoices: 4 }).shown[0]).toMatchObject({ id: 's_pendingPayments', count: 4 });
  });
  it('EN/FR parity', () => expect(Object.keys(homeFr).sort()).toEqual(Object.keys(homeEn).sort()));
});

describe('alert strip', () => {
  const n = (id: string, messageKey: string, readAt: string | null = null) => ({ id, messageKey, readAt, refType: 'lab_order', refId: 'l1', version: 1, createdAt: '2026-11-20T10:00:00Z' });
  it('falls back to unread emergency/urgent notifications, emergency first', () => {
    const a = alertStrip(undefined, [n('2', 'medication.dose_overdue'), n('1', 'result.critical_available'), n('3', 'task.assigned'), n('4', 'result.critical_available', 'x')]);
    expect(a.map((x) => [x.id, x.severity])).toEqual([['1', 'emergency'], ['2', 'urgent']]);
    expect(a[0]!.notificationId).toBe('1');
  });
  // PractitionerAlert (openapi on feat/alerting): kind, severity (emergency|urgent|important|routine), refType, refId, facilityId, at
  const sa = (kind: string, severity: 'emergency' | 'urgent' | 'important' | 'routine', refId: string, at = '2026-11-20T10:00:00Z') => ({ kind, severity, refType: 'x', refId, facilityId: 'F1', at });
  it('uses the dashboard alerts array when present: emergency first, important/routine not pinned', () => {
    const a = alertStrip([sa('news2_escalation', 'urgent', 'v1'), sa('emergency_code', 'emergency', 'b1'), sa('critical_result_unacknowledged', 'important', 'l1'), sa('x', 'routine', 'r')], [n('1', 'result.critical_available')]);
    expect(a.map((x) => [x.kind, x.severity, x.refId])).toEqual([['emergency_code', 'emergency', 'b1'], ['news2_escalation', 'urgent', 'v1']]);
    expect(a[0]!.id).toBe('emergency_code:x:b1');
  });
  it('drops emergency_code alerts when the broadcasts are pinned as cards', () => {
    expect(alertStrip([sa('emergency_code', 'emergency', 'b1'), sa('news2_escalation', 'urgent', 'v1')], undefined, { hideEmergencyCodes: true }).map((x) => x.kind)).toEqual(['news2_escalation']);
  });
  it('routes alerts by kind', () => {
    const rf = (x: { refType: string | null; refId: string | null }) => (x.refType === 'lab_order' ? `/(staff)/result/${x.refId}` : null);
    expect(alertRoute({ kind: 'emergency_code', refType: 'emergency_code_broadcast', refId: 'b1' }, rf)).toBe('/(staff)/emergency');
    expect(alertRoute({ kind: 'critical_result_unacknowledged', refType: 'lab_order', refId: 'l2' }, rf)).toBe('/(staff)/result/l2');
    expect(alertRoute({ kind: 'news2_escalation', refType: 'vitals', refId: 'v' }, rf)).toBe('/(staff)/queue');
  });
  it('maps server tile severities: important / routine are neutral', () => {
    const { shown } = resolveSections(PLAN.clinician, [ok('queue_waiting', 3, { order: 50, severity: 'important' }), ok('critical_results_unacknowledged', 1, { order: 10, severity: 'urgent' })], {});
    expect(shown.map((s) => [s.id, s.severity])).toEqual([['s_criticalResults', 'urgent'], ['s_todayClinic', 'normal']]);
  });
  it('emergency.* feed entries are emergency', () => {
    expect(alertStrip(undefined, [n('9', 'emergency.code_called')])[0]!.severity).toBe('emergency');
  });
});

describe('tabs', () => {
  it('max 5 tabs for every role, no Messages tab', () => {
    for (const r of ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier', 'accountant', 'saas_admin'] as AppRole[]) {
      const tabs = staffTabsFor([r]);
      expect(tabs.length).toBeLessThanOrEqual(5);
      expect(tabs as string[]).not.toContain('messages');
    }
  });
});

describe('home empty state (only "all clear" when counts were confirmed)', () => {
  it('dashboard loading or legacy counts loading -> loading', () => {
    expect(homeEmptyState('pending', [])).toBe('loading');
    expect(homeEmptyState('error', ['success', 'pending'])).toBe('loading');
  });
  it('dashboard failed and a legacy count failed, or nothing confirmed -> unavailable', () => {
    expect(homeEmptyState('error', ['success', 'error'])).toBe('unavailable');
    expect(homeEmptyState('error', ['off', 'off'])).toBe('unavailable');
    expect(homeEmptyState('off', [])).toBe('unavailable');
  });
  it('confirmed by the dashboard or by every legacy count asked for -> clear', () => {
    expect(homeEmptyState('success', ['error'])).toBe('clear');
    expect(homeEmptyState('error', ['success', 'off', 'success'])).toBe('clear');
  });
  it('unavailable text exists in EN and FR', () => {
    expect(homeEn.countsUnavailable).toBeTruthy();
    expect(homeFr.countsUnavailable).toBeTruthy();
  });
});

describe('"to sign" legacy fallback (dashboard 404)', () => {
  it('s_toSign uses the inbox summary count when there is no dashboard tile', () => {
    expect(PLAN.clinician.find((s) => s.id === 's_toSign')!.legacy).toBe('toSign');
    const { shown } = resolveSections(PLAN.clinician, undefined, { toSign: 4 });
    expect(shown.map((s) => [s.id, s.count])).toEqual([['s_toSign', 4]]);
  });
});
