/**
 * Clinical flow (pure): queue ticket normalisation, priority / acuity ordering, waiting-time chips, ticket routing steps and the
 * doctor's "ready for consult" list. No clinical thresholds live here: acuity comes from the server (pre-consult acuity carried on
 * the doctor work item, priority stat | urgent | routine), the waiting target is a clinic setting (ticket targetState).
 */
import type { QueueTicket, TicketAction, WorkItem } from '../api/types';

export const REFRESH_MS = 30_000;
/** Poll interval for live lists: every 30 s while the screen is focused, never in the background. */
export const refetchEvery = (focused: boolean): number | false => (focused ? REFRESH_MS : false);

/** `kind` is the server's SchedulingCatalogue.ServicePoint.kind (registration | triage | consultation | nursing | ...); absent on older servers. */
export interface ServicePoint { code: string; nameEn?: string | null; nameFr?: string | null; active?: boolean; version?: number; kind?: string | null }

// ---- cursor pagination ----------------------------------------------------------------------------------------------------
/** Safety cap for loadAllPages: 10 pages of 200 = 2000 open items. Hitting it is reported (`truncated`), never hidden. */
export const MAX_PAGES = 10;
export interface AllPages<T> { items: T[]; truncated: boolean }
/**
 * Follows nextCursor until the server has no more pages, so a clinical list is never silently cut at page 1. Stops at `maxPages`
 * (or when the server repeats a cursor) with truncated = true, which the screens show. A failing page rejects: nothing is guessed.
 */
export async function loadAllPages<T>(fetchPage: (cursor?: string) => Promise<{ items?: T[] | null; nextCursor?: string | null }>, maxPages: number = MAX_PAGES): Promise<AllPages<T>> {
  const items: T[] = [];
  const seen = new Set<string>();
  let cursor: string | undefined;
  for (let i = 0; i < maxPages; i++) {
    const page = await fetchPage(cursor);
    items.push(...(page?.items ?? []));
    const next = page?.nextCursor;
    if (!next) return { items, truncated: false };
    if (seen.has(next)) return { items, truncated: true };
    seen.add(next); cursor = next;
  }
  return { items, truncated: true };
}

/** Pull-to-refresh: refetches every source and settles when all have (a failed one shows its own error; it never blocks the spinner). */
export async function refetchAll(sources: readonly ({ refetch: () => unknown } | null | false | undefined)[]): Promise<void> {
  await Promise.allSettled(sources.map((q) => (q ? q.refetch() : undefined)));
}

/** Server TicketView {ticket: {tokenLabel, checkedInAt, ...}, currentWaitMinutes, targetState} or an already flat row -> QueueTicket. */
export function normTicket(raw: unknown): QueueTicket {
  const r = (raw ?? {}) as Record<string, unknown>;
  const inner = (r.ticket && typeof r.ticket === 'object' ? r.ticket : null) as Record<string, unknown> | null;
  const base: Record<string, unknown> = inner ? { ...inner, ...r } : { ...r };
  delete base.ticket;
  const num = (v: unknown) => (typeof v === 'number' ? v : null);
  return {
    ...base,
    id: String(base.id ?? ''),
    token: (base.token ?? base.tokenLabel ?? base.label) as string | undefined,
    status: String(base.status ?? '').toLowerCase(),
    waitMinutes: num(base.waitMinutes) ?? num(base.currentWaitMinutes),
    targetState: base.targetState as string | undefined,
    version: num(base.version) ?? undefined,
  } as QueueTicket;
}

// ---- priority -------------------------------------------------------------------------------------------------------------
/** stat > urgent > not yet triaged > routine. An untriaged patient's acuity is unknown, so they are seen before triaged routine patients. */
export type Priority = 'stat' | 'urgent' | 'untriaged' | 'routine';
const RANK: Record<Priority, number> = { stat: 0, urgent: 1, untriaged: 2, routine: 3 };
export const priorityRank = (p: Priority) => RANK[p];

/** Work item / server acuity words -> Priority (emergency = stat, high = urgent). Unknown words are routine, never hidden. */
export function toPriority(v: unknown): Priority {
  const s = String(v ?? '').toLowerCase();
  if (s === 'stat' || s === 'emergency' || s === 'critical') return 'stat';
  if (s === 'urgent' || s === 'high') return 'urgent';
  return 'routine';
}

/** Minutes since an ISO time (0 when missing or in the future). */
export function minutesSince(iso: string | null | undefined, now: number = Date.now()): number | null {
  if (!iso) return null;
  const t = Date.parse(iso);
  return Number.isNaN(t) ? null : Math.max(0, Math.floor((now - t) / 60_000));
}

/** "12 min" / "2 h 05" (same in EN and FR). */
export function formatAge(min: number | null | undefined): string {
  if (min == null) return '';
  if (min < 60) return `${min} min`;
  return `${Math.floor(min / 60)} h ${String(min % 60).padStart(2, '0')}`;
}

/** Work items: STAT > urgent > routine, then oldest first (createdAt; a due time in detail.dueAt wins when present). */
export function sortWork<T extends Pick<WorkItem, 'priority' | 'createdAt'> & { detail?: unknown }>(items: readonly T[]): T[] {
  const due = (w: T) => {
    const d = w.detail && typeof w.detail === 'object' ? (w.detail as Record<string, unknown>).dueAt : undefined;
    return String(d ?? w.createdAt ?? '');
  };
  return [...items].sort((a, b) => RANK[toPriority(a.priority)] - RANK[toPriority(b.priority)] || due(a).localeCompare(due(b)));
}

// ---- triage queue ---------------------------------------------------------------------------------------------------------
export interface QueueRow { ticket: QueueTicket; priority: Priority; patientName: string | null; waitMinutes: number | null; breached: boolean }

/**
 * Acuity per patient from the open doctor work items (created by the server when a pre-consult is saved, priority from the stored
 * acuity). A patient without one has not been triaged yet.
 */
export function acuityByPatient(doctorItems: readonly WorkItem[] | undefined): Map<string, { priority: Priority; patientName: string | null }> {
  const m = new Map<string, { priority: Priority; patientName: string | null }>();
  for (const w of doctorItems ?? []) {
    if (!w.patientId) continue;
    const p = toPriority((w.detail as Record<string, string> | undefined)?.acuity ?? w.priority);
    const cur = m.get(w.patientId);
    if (!cur || RANK[p] < RANK[cur.priority]) m.set(w.patientId, { priority: p, patientName: w.patientName ?? cur?.patientName ?? null });
  }
  return m;
}

/** Waiting tickets sorted by acuity, then arrival (check-in time, else the longest wait first). */
export function sortQueue(tickets: readonly QueueTicket[], acuity: Map<string, { priority: Priority; patientName: string | null }>): QueueRow[] {
  const arrival = (t: QueueTicket) => {
    const c = typeof t.checkedInAt === 'string' ? Date.parse(t.checkedInAt) : NaN;
    return Number.isNaN(c) ? -(t.waitMinutes ?? 0) * 60_000 : c;
  };
  return tickets.map((t) => {
    const a = t.patientId ? acuity.get(t.patientId) : undefined;
    return { ticket: t, priority: a?.priority ?? 'untriaged', patientName: t.patientName ?? a?.patientName ?? null, waitMinutes: t.waitMinutes ?? null, breached: t.targetState === 'EXCEEDED' };
  }).sort((x, y) => RANK[x.priority] - RANK[y.priority] || arrival(x.ticket) - arrival(y.ticket));
}

// ---- service points -------------------------------------------------------------------------------------------------------
const TRIAGE_RE = /triage|tri\b|^tri/i;
const CONSULT_RE = /consult|doctor|docteur|m[ée]decin|\bdoc|room|salle|cabinet|opd|clinic/i;
const label = (p: ServicePoint) => `${p.code} ${p.nameEn ?? ''} ${p.nameFr ?? ''}`;
const kindOf = (p: ServicePoint): string | null => (typeof p.kind === 'string' && p.kind.trim() ? p.kind.trim().toLowerCase() : null);
/** The server's `kind` decides when present; the name is only a fallback for points without one (older servers / unclassified points). */
export const isTriagePoint = (p: ServicePoint) => { const k = kindOf(p); return k ? k === 'triage' : TRIAGE_RE.test(label(p)); };
/** Consultation rooms: kind 'consultation', else by name when the point has no kind (the nurse can always pick another point). */
export const isConsultPoint = (p: ServicePoint) => { const k = kindOf(p); return k ? k === 'consultation' : !isTriagePoint(p) && CONSULT_RE.test(label(p)); };
export function pointName(p: ServicePoint, lang: 'en' | 'fr'): string { return (lang === 'fr' ? p.nameFr || p.nameEn : p.nameEn || p.nameFr) || p.code; }
export function splitPoints(points: readonly ServicePoint[] | undefined, current?: string | null): { consult: ServicePoint[]; other: ServicePoint[] } {
  const active = (points ?? []).filter((p) => p.active !== false && p.code !== current);
  return { consult: active.filter(isConsultPoint), other: active.filter((p) => !isConsultPoint(p)) };
}

// ---- routing --------------------------------------------------------------------------------------------------------------
/** Transitions needed to move a ticket to another service point: the server only routes a served ticket (waiting -> called -> served -> route). */
export function routeSteps(status: string): TicketAction[] {
  switch (status) {
    case 'waiting': return ['call', 'serve', 'route'];
    case 'called': return ['serve', 'route'];
    case 'served': case 'serving': return ['route'];
    default: return [];
  }
}

export type Transition = (id: string, action: TicketAction, version: number, servicePointCode?: string) => Promise<QueueTicket>;
/** Runs the steps in order, each with If-Match = the version the previous step returned. Throws on the first failure (nothing is guessed). */
export async function routeTicket(t: QueueTicket, servicePointCode: string, transition: Transition): Promise<QueueTicket> {
  const steps = routeSteps(t.status);
  if (!steps.length) throw new Error(`ticket status ${t.status} cannot be routed`);
  let cur = t;
  for (const a of steps) cur = await transition(cur.id, a, cur.version ?? 0, a === 'route' ? servicePointCode : undefined);
  return cur;
}

/** The patient's current (not exited) ticket, newest first as the server lists them. */
export function activeTicket(tickets: readonly QueueTicket[] | undefined): QueueTicket | null {
  return (tickets ?? []).find((t) => t.status !== 'exited') ?? null;
}

// ---- doctor: ready for consult --------------------------------------------------------------------------------------------
export interface ReadyRow { id: string; patientId: string | null; patientName: string; priority: Priority; waitedMinutes: number | null; room: string | null; item: WorkItem }

/**
 * Open doctor work items (triage completed) sorted by acuity then the longest wait. With a room selected, only patients whose
 * waiting ticket is at that room are kept (the backend has no per-doctor assignment; rooms are service points).
 */
export function readyForConsult(doctorItems: readonly WorkItem[] | undefined, tickets: readonly QueueTicket[] | undefined, room: string | null, now: number = Date.now()): ReadyRow[] {
  const roomOf = new Map<string, string>();
  for (const t of tickets ?? []) if (t.patientId && t.servicePointCode && t.status !== 'exited' && !roomOf.has(t.patientId)) roomOf.set(t.patientId, t.servicePointCode);
  return (doctorItems ?? [])
    .filter((w) => w.status == null || w.status === 'open')
    .map((w) => ({
      id: w.id, patientId: w.patientId ?? null, patientName: w.patientName ?? w.title, item: w,
      priority: toPriority((w.detail as Record<string, string> | undefined)?.acuity ?? w.priority),
      waitedMinutes: minutesSince(w.createdAt, now), room: w.patientId ? roomOf.get(w.patientId) ?? null : null,
    }))
    .filter((r) => !room || r.room === room)
    .sort((a, b) => RANK[a.priority] - RANK[b.priority] || (b.waitedMinutes ?? 0) - (a.waitedMinutes ?? 0));
}
