/**
 * Role home plan (pure): ordered sections per role, each fed by a practitioner-dashboard tile or a legacy count.
 * Supports the optional tile `order` / `severity` and dashboard `alerts` (feat/alerting) and falls back when they are absent.
 */
import type { AppRole } from '../auth/roles';
import type { HomeKey } from './strings';

import type { PractitionerAlert } from '../api/endpoints';

/** Display tone. The server's severities (emergency | urgent | important | routine) map with toSeverity. */
export type Severity = 'emergency' | 'urgent' | 'normal';
export const toSeverity = (s: string | null | undefined): Severity | null => (s === 'emergency' ? 'emergency' : s === 'urgent' ? 'urgent' : s ? 'normal' : null);
/** PractitionerDashboardTile: `order` and `severity` (emergency | urgent | important | routine) come from feat/alerting. */
export interface Tile { key: string; count: number | null; status: string; order?: number | null; severity?: string | null }
export interface ServerAlert { id: string; severity: Severity; kind?: string | null; messageKey?: string | null; title?: string | null; refType?: string | null; refId?: string | null; notificationId?: string | null; version?: number | null; createdAt?: string | null }
export type HomeRole = 'clinician' | 'triage_nurse' | 'ward_nurse' | 'pharmacist' | 'pharmacy_assistant' | 'lab_technician' | 'radiographer' | 'cashier' | 'admin';
/** sumTiles: the count is the sum of these tiles when every one is ok (e.g. doses due + overdue); takes precedence over tile. */
export interface SectionDef { id: HomeKey; tile?: string; sumTiles?: string[]; legacy?: LegacyKey; route: string; icon: string; severity?: Severity }
export type LegacyKey = 'queue' | 'breaches' | 'dosesDue' | 'dosesOverdue' | 'labOpen' | 'labCritical' | 'work' | 'invoices' | 'handovers' | 'toSign';

const S = (id: HomeKey, route: string, icon: string, src: { tile?: string; sumTiles?: string[]; legacy?: LegacyKey; severity?: Severity }): SectionDef => ({ id, route, icon, ...src });
export const PLAN: Record<HomeRole, SectionDef[]> = {
  clinician: [
    S('s_criticalResults', '/(staff)/lab', 'alert-circle-outline', { tile: 'critical_results_unacknowledged', legacy: 'labCritical', severity: 'emergency' }),
    S('s_deteriorating', '/(staff)/queue', 'pulse-outline', { tile: 'early_warning_alerts', severity: 'urgent' }),
    S('s_myPatients', '/(staff)/ready', 'people-outline', { tile: 'worklist_doctor_open', legacy: 'work' }),
    S('s_urgentChats', '/(staff)/notifications', 'chatbubbles-outline', {}),
    S('s_todayClinic', '/(staff)/queue', 'time-outline', { tile: 'queue_waiting', legacy: 'queue' }),
    S('s_toSign', '/(staff)/(tabs)/inbox', 'create-outline', { tile: 'inbox_unsigned_mine', legacy: 'toSign' }),
    S('s_handover', '/(staff)/handovers', 'swap-horizontal-outline', { legacy: 'handovers' }),
  ],
  triage_nurse: [
    S('s_queueAcuity', '/(staff)/queue', 'people-outline', { tile: 'queue_waiting', legacy: 'queue' }),
    S('s_breaches', '/(staff)/queue', 'hourglass-outline', { legacy: 'breaches', severity: 'urgent' }),
    S('s_redFlags', '/(staff)/queue', 'pulse-outline', { tile: 'early_warning_alerts', severity: 'urgent' }),
    S('s_vitalsDue', '/(staff)/worklist/triage', 'thermometer-outline', { tile: 'worklist_triage_open', legacy: 'work' }),
    S('s_dosesOverdue', '/(staff)/emar', 'medkit-outline', { tile: 'emar_doses_overdue', legacy: 'dosesOverdue', severity: 'urgent' }),
    S('s_dosesDue', '/(staff)/emar', 'medkit-outline', { tile: 'emar_doses_due', legacy: 'dosesDue' }),
  ],
  // feat/rbac-tightening: ward work only (the triage queue stays with triage_nurse). Owner order: my patients with due/overdue doses, NEWS2 due,
  // high-alert medication, handover, tasks. Handover counts the open handovers of the facility (GET /outpatient-clinical/handovers?status=open).
  // High-alert / tasks have no server count yet: they collapse into "nothing pending" until one exists.
  ward_nurse: [
    S('s_wardPatients', '/(staff)/emar', 'people-outline', { sumTiles: ['emar_doses_due', 'emar_doses_overdue'], legacy: 'dosesDue', severity: 'urgent' }),
    // observations due (PractitionerService.earlyWarning: early_warning_obs_due, severity "important"), not the escalation count (early_warning_alerts)
    S('s_news2Due', '/(staff)/(tabs)/patients', 'pulse-outline', { tile: 'early_warning_obs_due' }),
    S('s_highAlertMeds', '/(staff)/emar', 'warning-outline', {}),
    S('s_handover', '/(staff)/handovers', 'swap-horizontal-outline', { legacy: 'handovers' }),
    S('s_wardTasks', '/(staff)/(tabs)/tasks', 'checkbox-outline', {}),
  ],
  pharmacist: [
    S('s_verifyStat', '/(staff)/pharmacy', 'flash-outline', { tile: 'worklist_pharmacy_urgent', severity: 'urgent' }),
    S('s_dispense', '/(staff)/pharmacy', 'bandage-outline', { tile: 'worklist_pharmacy_open', legacy: 'work' }),
  ],
  // counter work under a pharmacist's supervision: no STAT verification
  pharmacy_assistant: [
    S('s_dispense', '/(staff)/pharmacy', 'bandage-outline', { tile: 'worklist_pharmacy_open', legacy: 'work' }),
    S('s_counterSales', '/(staff)/worklist/pharmacy', 'cart-outline', { legacy: 'work' }),
  ],
  lab_technician: [
    S('s_criticalToPhone', '/(staff)/lab', 'call-outline', { legacy: 'labCritical', severity: 'emergency' }),
    S('s_statSamples', '/(staff)/lab', 'flash-outline', { tile: 'lab_orders_stat_open', severity: 'urgent' }),
    S('s_collect', '/(staff)/lab', 'flask-outline', { tile: 'lab_orders_pending', legacy: 'labOpen' }),
    S('s_inProgress', '/(staff)/lab', 'hourglass-outline', { tile: 'lab_orders_in_progress' }),
    S('s_toRelease', '/(staff)/worklist/lab', 'checkmark-done-outline', { tile: 'worklist_lab_open', legacy: 'work' }),
  ],
  radiographer: [S('s_urgentStudies', '/(staff)/worklist/imaging', 'scan-outline', { legacy: 'work' })],
  cashier: [S('s_pendingPayments', '/(staff)/worklist/cashier', 'cash-outline', { legacy: 'invoices' })],
  admin: [
    S('s_criticalResults', '/(staff)/lab', 'alert-circle-outline', { tile: 'critical_results_unacknowledged', severity: 'emergency' }),
    S('s_operational', '/(staff)/(tabs)/tasks', 'grid-outline', { tile: 'queue_waiting', legacy: 'queue' }),
    S('s_approvals', '/(staff)/shifts/swaps', 'checkmark-circle-outline', {}),
  ],
};

/** Roles whose home has a handover section fed by the open-handover count. */
export const homeNeedsHandovers = (r: HomeRole | null): boolean => !!r && PLAN[r].some((d) => d.legacy === 'handovers');
/** Pages of 50 followed for the count; beyond this the count is a floor (the section still shows, never collapses). */
export const HANDOVER_COUNT_PAGES = 4;
/** Open handovers of the facility, following nextCursor (bounded). A failing page rejects, so a partial count is never shown. */
export async function countOpenHandovers(fetchPage: (cursor?: string) => Promise<{ items?: unknown[] | null; nextCursor?: string | null }>, maxPages: number = HANDOVER_COUNT_PAGES): Promise<number> {
  let n = 0; let cursor: string | undefined;
  for (let i = 0; i < maxPages; i++) {
    const page = await fetchPage(cursor);
    n += page?.items?.length ?? 0;
    if (!page?.nextCursor || page.nextCursor === cursor) break;
    cursor = page.nextCursor;
  }
  return n;
}

/**
 * The role's work list shown at the top of Home (top rows with patient line, priority chip and age), above the count sections.
 * triageQueue = waiting tickets by acuity; ready = doctor's triaged patients; otherwise an operations work queue.
 */
export type HomeList = 'triageQueue' | 'ready' | 'pharmacy' | 'lab' | 'imaging' | 'cashier';
export const HOME_LIST: Record<HomeRole, HomeList | null> = {
  clinician: 'ready', triage_nurse: 'triageQueue', pharmacist: 'pharmacy', pharmacy_assistant: 'pharmacy', lab_technician: 'lab',
  radiographer: 'imaging', cashier: 'cashier', admin: null, ward_nurse: null,
};
export const HOME_LIST_ROWS = 5;
/** The home list when the role can use it in this workspace (queue screen for the triage list, the work queue otherwise). */
export function homeList(role: HomeRole | null, canQueue: boolean, queues: readonly string[]): HomeList | null {
  const l = role ? HOME_LIST[role] : null;
  if (!l) return null;
  if (l === 'triageQueue') return canQueue ? l : null;
  if (l === 'ready') return queues.includes('doctor') ? l : null;
  return queues.includes(l) ? l : null;
}

export function homeRole(roles: readonly AppRole[]): HomeRole | null {
  for (const r of ['clinician', 'triage_nurse', 'ward_nurse', 'pharmacist', 'pharmacy_assistant', 'lab_technician', 'radiographer', 'cashier', 'admin'] as const) if (roles.includes(r)) return r;
  return null;
}

export interface Resolved extends SectionDef { count: number; severity: Severity }
/**
 * Count each section from its tile (status ok) or the legacy count; sections with nothing (0, unavailable, no source)
 * are collapsed. Tile `order` (when the server sends it) reorders; tile `severity` overrides the default tone.
 */
export function resolveSections(defs: SectionDef[], tiles: Tile[] | undefined, legacy: Partial<Record<LegacyKey, number | undefined>>): { shown: Resolved[]; collapsed: SectionDef[] } {
  const byKey = new Map((tiles ?? []).map((t) => [t.key, t]));
  const shown: (Resolved & { o: number })[] = []; const collapsed: SectionDef[] = [];
  defs.forEach((d, i) => {
    const t = d.tile ? byKey.get(d.tile) : undefined;
    const parts = d.sumTiles?.map((k) => byKey.get(k));
    const summed = parts && parts.length && parts.every((p) => p && p.status === 'ok' && p.count != null) ? parts.reduce((a, p) => a + (p!.count ?? 0), 0) : undefined;
    const n = summed !== undefined ? summed : t && t.status === 'ok' && t.count != null ? t.count : d.legacy ? legacy[d.legacy] : undefined;
    if (!n) { collapsed.push(d); return; }
    shown.push({ ...d, count: n, severity: toSeverity(t?.severity) ?? d.severity ?? 'normal', o: t?.order ?? 1000 + i });
  });
  const hasOrder = (tiles ?? []).some((t) => t.order != null);
  if (hasOrder) shown.sort((a, b) => a.o - b.o);
  return { shown: shown.map(({ o: _o, ...r }) => r), collapsed };
}

/** Alert strip: server alerts when present, else unread emergency/urgent notifications of the feed. Emergency first. */
const EMERGENCY_KEYS = /^(emergency\.|result\.critical|result_critical|message\.(stat|break_glass)|result\.routed|result\.critical_unacknowledged)/;
const URGENT_KEYS = /^(medication\.dose_overdue|message\.urgent|shift\.clock_in_reminder)/;
/** Dashboard `alerts` (PractitionerAlert: kind, severity, refType, refId, facilityId, at) as strip entries; important / routine are not pinned. */
export function fromDashboardAlerts(alerts: readonly PractitionerAlert[] | undefined): ServerAlert[] {
  return (alerts ?? []).flatMap((a) => {
    const severity = toSeverity(a.severity);
    if (severity !== 'emergency' && severity !== 'urgent') return [];
    return [{ id: `${a.kind}:${a.refType}:${a.refId}`, severity, kind: a.kind, refType: a.refType, refId: a.refId, createdAt: a.at ?? null }];
  });
}
/**
 * Alert strip: server alerts when present, else unread emergency/urgent notifications of the feed. Emergency first, then newest.
 * `hideEmergencyCodes` drops emergency_code alerts when the home already pins the active broadcasts themselves.
 */
export function alertStrip(server: readonly PractitionerAlert[] | undefined, feed: { id: string; messageKey: string; readAt: string | null; refType: string | null; refId: string | null; version: number; createdAt: string }[] | undefined, opts: { hideEmergencyCodes?: boolean } = {}): ServerAlert[] {
  const fromServer = fromDashboardAlerts(server).filter((a) => !(opts.hideEmergencyCodes && a.kind === 'emergency_code'));
  const list: ServerAlert[] = server?.length ? fromServer
    : (feed ?? []).filter((n) => !n.readAt && (EMERGENCY_KEYS.test(n.messageKey) || URGENT_KEYS.test(n.messageKey)))
      .map((n) => ({ id: n.id, severity: EMERGENCY_KEYS.test(n.messageKey) ? 'emergency' : 'urgent', messageKey: n.messageKey, refType: n.refType, refId: n.refId, notificationId: n.id, version: n.version, createdAt: n.createdAt }));
  const rank = (a: ServerAlert) => (a.severity === 'emergency' ? 0 : 1);
  return [...list].sort((a, b) => rank(a) - rank(b) || (b.createdAt ?? '').localeCompare(a.createdAt ?? ''));
}

/** Where a strip entry leads. */
export function alertRoute(a: Pick<ServerAlert, 'kind' | 'refType' | 'refId'>, routeFor: (n: { refType: string | null; refId: string | null; messageKey: string }) => string | null): string | null {
  if (a.kind === 'emergency_code') return '/(staff)/emergency';
  const r = routeFor({ refType: a.refType ?? null, refId: a.refId ?? null, messageKey: '' });
  if (r) return r;
  if (a.kind === 'news2_escalation') return '/(staff)/queue';
  if (a.kind === 'critical_result_unacknowledged') return '/(staff)/lab';
  return null;
}

/** State of one count source: disabled (not asked for this role), loading, failed, or confirmed. */
export type SourceState = 'off' | 'pending' | 'error' | 'success';
export type HomeEmpty = 'loading' | 'unavailable' | 'clear';
/**
 * What the home shows when no section has anything: "all clear" only when the counts were confirmed.
 * The dashboard counts as confirmation; when it failed, every legacy count asked for must have loaded.
 */
export function homeEmptyState(dashboard: SourceState, legacy: SourceState[]): HomeEmpty {
  if (dashboard === 'pending') return 'loading';
  if (dashboard === 'success') return 'clear';
  const on = legacy.filter((x) => x !== 'off');
  if (on.some((x) => x === 'pending')) return 'loading';
  if (!on.length || on.some((x) => x === 'error')) return 'unavailable';
  return 'clear';
}
