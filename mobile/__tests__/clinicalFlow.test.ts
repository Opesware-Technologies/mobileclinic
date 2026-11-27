/** Clinical flow: queue sorting by acuity then arrival, worklist priority sort, refresh interval, routing steps, ready-for-consult list, home list. */
import type { QueueTicket, WorkItem } from '../src/api/types';
import { loadAllPages, MAX_PAGES, refetchAll, acuityByPatient, activeTicket, refetchEvery, REFRESH_MS, formatAge, isConsultPoint, isTriagePoint, normTicket, readyForConsult, routeSteps, routeTicket, sortQueue, sortWork, splitPoints, toPriority } from '../src/flow/logic';
import { flowEn, flowFr } from '../src/flow/strings';
import { homeList, HOME_LIST } from '../src/home/plan';
import { demoFetch } from '../src/demo/demo';
import { endpoints } from '../src/api/endpoints';
import type { ApiClient } from '../src/api/client';


const NOW = Date.parse('2026-11-21T10:00:00Z');
const ago = (m: number) => new Date(NOW - m * 60_000).toISOString();
const tk = (id: string, patientId: string, checkedMinAgo: number, extra: Partial<QueueTicket> = {}): QueueTicket =>
  ({ id, patientId, token: id.toUpperCase(), status: 'waiting', checkedInAt: ago(checkedMinAgo), waitMinutes: checkedMinAgo, version: 1, ...extra });
const wi = (id: string, patientId: string, priority: WorkItem['priority'], createdMinAgo: number, detail?: Record<string, string>): WorkItem =>
  ({ id, queue: 'doctor', patientId, patientName: `P ${patientId}`, title: 'Consultation', priority, status: 'open', createdAt: ago(createdMinAgo), version: 1, detail });

describe('normTicket', () => {
  it('flattens the server TicketView and keeps flat rows', () => {
    const n = normTicket({ ticket: { id: 't9', tokenLabel: 'B1', patientId: 'p9', status: 'WAITING', version: 4, checkedInAt: ago(5) }, currentWaitMinutes: 5, targetState: 'EXCEEDED' });
    expect(n).toMatchObject({ id: 't9', token: 'B1', patientId: 'p9', status: 'waiting', version: 4, waitMinutes: 5, targetState: 'EXCEEDED' });
    expect(n.ticket).toBeUndefined();
    expect(normTicket({ id: 't1', token: 'A1', status: 'called', waitMinutes: 2 })).toMatchObject({ id: 't1', token: 'A1', status: 'called', waitMinutes: 2 });
  });
});

describe('priority sorting', () => {
  it('maps server words', () => {
    expect(['stat', 'emergency', 'urgent', 'high', 'routine', undefined].map(toPriority)).toEqual(['stat', 'stat', 'urgent', 'urgent', 'routine', 'routine']);
  });
  it('worklists: STAT > urgent > routine, then oldest (due time wins)', () => {
    const items = [wi('r-old', 'a', 'routine', 90), wi('u-new', 'b', 'urgent', 5), wi('s', 'c', 'stat', 1), wi('u-old', 'd', 'urgent', 50), wi('r-due', 'e', 'routine', 10, { dueAt: ago(200) })];
    expect(sortWork(items).map((w) => w.id)).toEqual(['s', 'u-old', 'u-new', 'r-due', 'r-old']);
  });
  it('triage queue: acuity (STAT, urgent, not yet triaged, routine), then arrival', () => {
    const acuity = acuityByPatient([wi('w1', 'p-stat', 'routine', 1, { acuity: 'emergency' }), wi('w2', 'p-urg', 'urgent', 2), wi('w3', 'p-rout', 'routine', 3)]);
    const rows = sortQueue([tk('a', 'p-rout', 60), tk('b', 'p-new1', 10), tk('c', 'p-urg', 5), tk('d', 'p-new2', 30), tk('e', 'p-stat', 1)], acuity);
    expect(rows.map((r) => r.ticket.id)).toEqual(['e', 'c', 'd', 'b', 'a']);
    expect(rows.map((r) => r.priority)).toEqual(['stat', 'urgent', 'untriaged', 'untriaged', 'routine']);
    expect(rows[0]!.patientName).toBe('P p-stat');
  });
  it('arrival falls back to the longest wait when check-in time is missing; breach flagged from targetState', () => {
    const rows = sortQueue([tk('x', 'p1', 0, { checkedInAt: undefined, waitMinutes: 5 }), tk('y', 'p2', 0, { checkedInAt: undefined, waitMinutes: 40, targetState: 'EXCEEDED' })], new Map());
    expect(rows.map((r) => r.ticket.id)).toEqual(['y', 'x']);
    expect(rows[0]!.breached).toBe(true);
  });
  it('formats ages', () => { expect([formatAge(7), formatAge(65), formatAge(null)]).toEqual(['7 min', '1 h 05', '']); });
});

describe('refresh', () => {
  it('polls every 30 s while focused, never in the background', () => {
    expect(REFRESH_MS).toBe(30_000);
    expect(refetchEvery(true)).toBe(30_000);
    expect(refetchEvery(false)).toBe(false);
  });
});

describe('routing after triage', () => {
  const points = [{ code: 'TRIAGE', nameEn: 'Triage' }, { code: 'CONSULT-1', nameEn: 'Consultation room 1' }, { code: 'SALLE2', nameFr: 'Salle 2' }, { code: 'LAB', nameEn: 'Laboratory' }, { code: 'OLD', nameEn: 'Room 9', active: false }];
  it('classifies and splits service points (excludes the current and inactive ones)', () => {
    expect(isTriagePoint(points[0]!)).toBe(true);
    expect(isConsultPoint(points[0]!)).toBe(false);
    const s = splitPoints(points, 'TRIAGE');
    expect(s.consult.map((p) => p.code)).toEqual(['CONSULT-1', 'SALLE2']);
    expect(s.other.map((p) => p.code)).toEqual(['LAB']);
  });
  it('uses the server kind when present; the name is only a fallback for points without one', () => {
    // a consultation room whose name says nothing, and a point named "Triage room" that is really the cashier
    expect(isConsultPoint({ code: 'B12', nameEn: 'Blue door', kind: 'consultation' })).toBe(true);
    expect(isTriagePoint({ code: 'N1', nameEn: 'Nurse desk', kind: 'TRIAGE' })).toBe(true);
    expect(isTriagePoint({ code: 'TRIAGE-PAY', nameEn: 'Triage room', kind: 'cashier' })).toBe(false);
    expect(isConsultPoint({ code: 'TRIAGE-PAY', nameEn: 'Triage room', kind: 'cashier' })).toBe(false);
    expect(isConsultPoint({ code: 'CLINIC-LAB', nameEn: 'Clinic laboratory', kind: 'laboratory' })).toBe(false);
    expect(isConsultPoint({ code: 'T2', nameEn: 'Triage 2', kind: 'consultation' })).toBe(true);
    // no kind (null / blank / absent): name matching still applies
    expect(isConsultPoint({ code: 'SALLE2', nameFr: 'Salle 2', kind: null })).toBe(true);
    expect(isTriagePoint({ code: 'TRIAGE', nameEn: 'Triage', kind: ' ' })).toBe(true);
    const s = splitPoints([{ code: 'A', nameEn: 'Blue door', kind: 'consultation' }, { code: 'ROOM-X', nameEn: 'Room X', kind: 'procedure' }, { code: 'CONSULT-9', nameEn: 'Consultation 9' }]);
    expect(s.consult.map((p) => p.code)).toEqual(['A', 'CONSULT-9']);
    expect(s.other.map((p) => p.code)).toEqual(['ROOM-X']);
  });
  it('steps per status: the server only routes a served ticket', () => {
    expect(routeSteps('waiting')).toEqual(['call', 'serve', 'route']);
    expect(routeSteps('called')).toEqual(['serve', 'route']);
    expect(routeSteps('served')).toEqual(['route']);
    expect(routeSteps('exited')).toEqual([]);
  });
  it('runs call -> serve -> route with If-Match chained from each response, servicePointCode only on route', async () => {
    const calls: [string, number, string | undefined][] = [];
    const transition = jest.fn(async (id: string, action: 'call' | 'serve' | 'route' | 'exit', version: number, sp?: string) => {
      calls.push([action, version, sp]);
      return { id, status: action === 'call' ? 'called' : action === 'serve' ? 'served' : 'waiting', version: version + 1, servicePointCode: sp ?? 'TRIAGE' } as QueueTicket;
    });
    const out = await routeTicket(tk('t1', 'p1', 5, { version: 7 }), 'CONSULT-1', transition);
    expect(calls).toEqual([['call', 7, undefined], ['serve', 8, undefined], ['route', 9, 'CONSULT-1']]);
    expect(out).toMatchObject({ status: 'waiting', servicePointCode: 'CONSULT-1', version: 10 });
  });
  it('stops at the first failure and refuses an exited ticket', async () => {
    const transition = jest.fn().mockResolvedValueOnce({ id: 't1', status: 'called', version: 2 }).mockRejectedValueOnce(new Error('412'));
    await expect(routeTicket(tk('t1', 'p1', 5), 'CONSULT-1', transition)).rejects.toThrow('412');
    expect(transition).toHaveBeenCalledTimes(2);
    await expect(routeTicket(tk('t2', 'p1', 5, { status: 'exited' }), 'X', transition)).rejects.toThrow();
  });
  it('picks the active ticket', () => {
    expect(activeTicket([tk('a', 'p', 1, { status: 'exited' }), tk('b', 'p', 2)])?.id).toBe('b');
    expect(activeTicket([])).toBeNull();
  });
});

describe('ready for consult', () => {
  const items = [wi('r', 'p1', 'routine', 60), wi('s', 'p2', 'routine', 5, { acuity: 'emergency' }), wi('u1', 'p3', 'urgent', 10), wi('u2', 'p4', 'urgent', 30), { ...wi('done', 'p5', 'stat', 1), status: 'done' as const }];
  const tickets = [tk('t1', 'p1', 60, { servicePointCode: 'CONSULT-1' }), tk('t3', 'p3', 10, { servicePointCode: 'CONSULT-2' }), tk('t2', 'p2', 5, { servicePointCode: 'CONSULT-1' })];
  it('acuity first, then the longest wait; done items dropped', () => {
    const rows = readyForConsult(items, tickets, null, NOW);
    expect(rows.map((r) => r.id)).toEqual(['s', 'u2', 'u1', 'r']);
    expect(rows[0]).toMatchObject({ priority: 'stat', room: 'CONSULT-1', waitedMinutes: 5, patientId: 'p2' });
  });
  it('filters to a room', () => {
    expect(readyForConsult(items, tickets, 'CONSULT-1', NOW).map((r) => r.id)).toEqual(['s', 'r']);
  });
});

describe('home work list', () => {
  it('each working role has a list; gated by the workspace', () => {
    expect(HOME_LIST.clinician).toBe('ready');
    expect(HOME_LIST.triage_nurse).toBe('triageQueue');
    expect(homeList('triage_nurse', false, ['triage'])).toBeNull();
    expect(homeList('clinician', true, ['doctor'])).toBe('ready');
    expect(homeList('clinician', true, ['pharmacy'])).toBeNull();
    expect(homeList('pharmacist', false, ['pharmacy'])).toBe('pharmacy');
    expect(homeList('admin', true, ['doctor'])).toBeNull();
  });
});

describe('loading every page of the doctor queue', () => {
  const pager = (pages: number, per = 2) => {
    const cursors: (string | undefined)[] = [];
    const fetchPage = async (cursor?: string) => {
      cursors.push(cursor);
      const n = cursor ? Number(cursor) : 0;
      return { items: Array.from({ length: per }, (_, i) => wi(`w${n}-${i}`, `p${n}-${i}`, 'routine', 60 - n)), nextCursor: n + 1 < pages ? String(n + 1) : null };
    };
    return { cursors, fetchPage };
  };
  it('follows nextCursor to the last page', async () => {
    const p = pager(3);
    const all = await loadAllPages(p.fetchPage);
    expect(all.items).toHaveLength(6);
    expect(all.truncated).toBe(false);
    expect(p.cursors).toEqual([undefined, '1', '2']);
  });
  it('a STAT patient on page 2 reaches the ready list and is not labelled untriaged in the queue', async () => {
    const pages = [{ items: [wi('w1', 'p1', 'routine', 50)], nextCursor: 'c2' }, { items: [wi('w2', 'p2', 'stat', 1, { acuity: 'emergency' })], nextCursor: null }];
    const all = await loadAllPages(async (c?: string) => pages[c ? 1 : 0]!);
    expect(readyForConsult(all.items, [], null, NOW)[0]).toMatchObject({ patientId: 'p2', priority: 'stat' });
    expect(sortQueue([tk('t1', 'p1', 50), tk('t2', 'p2', 1)], acuityByPatient(all.items))[0]).toMatchObject({ priority: 'stat', ticket: { id: 't2' } });
  });
  it('stops at the cap and says so (never silently truncated)', async () => {
    const p = pager(1000);
    const all = await loadAllPages(p.fetchPage);
    expect(p.cursors).toHaveLength(MAX_PAGES);
    expect(all.truncated).toBe(true);
    expect(all.items).toHaveLength(MAX_PAGES * 2);
    expect((await loadAllPages(pager(2).fetchPage, 2)).truncated).toBe(false);
  });
  it('a server that repeats a cursor is reported as truncated, not looped', async () => {
    let calls = 0;
    const all = await loadAllPages(async () => { calls++; return { items: [wi(`w${calls}`, 'p', 'routine', 1)], nextCursor: 'same' }; });
    expect(calls).toBe(2);
    expect(all.truncated).toBe(true);
  });
  it('a failing page rejects (no partial clinical list)', async () => {
    await expect(loadAllPages(async (c?: string) => { if (c) throw new Error('offline'); return { items: [wi('w1', 'p1', 'stat', 1)], nextCursor: 'c2' }; })).rejects.toThrow('offline');
  });
  it('workQueueAll sends status, limit and the cursor of each page', async () => {
    const calls: unknown[] = [];
    const client = { get: async (path: string, q?: { cursor?: string }) => { calls.push([path, q]); return q?.cursor ? { items: [wi('w2', 'p2', 'stat', 1)], nextCursor: null } : { items: [wi('w1', 'p1', 'routine', 5)], nextCursor: 'c2' }; } } as unknown as ApiClient;
    const all = await endpoints(client).workQueueAll('doctor');
    expect(all.items.map((w) => w.id)).toEqual(['w1', 'w2']);
    expect(calls).toEqual([
      ['/api/v1/hospital-operations/queues/doctor', { status: 'open', limit: 200, cursor: undefined }],
      ['/api/v1/hospital-operations/queues/doctor', { status: 'open', limit: 200, cursor: 'c2' }],
    ]);
  });
});

describe('pull-to-refresh', () => {
  it('refetches every enabled source and settles even when one fails', async () => {
    const done: string[] = [];
    const src = (n: string, fail = false) => ({ refetch: async () => { done.push(n); if (fail) throw new Error(n); } });
    await expect(refetchAll([src('work'), src('tickets', true), false, null, src('points')])).resolves.toBeUndefined();
    expect(done).toEqual(['work', 'tickets', 'points']);
  });
  it('the ready screen pulls the work and ticket queries, not only points and lab', () => {
    const fs = jest.requireActual('fs') as typeof import('fs');
    const screen = fs.readFileSync(`${__dirname}/../app/(staff)/ready.tsx`, 'utf8');
    expect(screen).toContain('ready.refetch()');
    expect(screen).toContain('refreshing={pulling}');
    expect(screen).not.toContain('refreshing={false}');
    const ui = fs.readFileSync(`${__dirname}/../src/flow/ui.tsx`, 'utf8');
    expect(ui).toContain('refetchAll([work, ticketsOn && tickets])');
  });
});

describe('strings and demo', () => {
  it('demo service points carry the server kind', async () => {
    const sp = await (await demoFetch('https://demo/api/v1/outpatient-clinical/patient-queue/service-points')).json();
    expect(sp.filter(isConsultPoint).map((p: { code: string }) => p.code)).toEqual(['CONSULT-1', 'CONSULT-2']);
    expect(sp.filter(isTriagePoint).map((p: { code: string }) => p.code)).toEqual(['TRIAGE']);
  });
  it('EN and FR have the same keys, none empty', () => {
    expect(Object.keys(flowFr).sort()).toEqual(Object.keys(flowEn).sort());
    for (const v of [...Object.values(flowEn), ...Object.values(flowFr)]) expect(v.trim()).not.toBe('');
  });
  it('demo serves service points, a sorted-able doctor queue and a server-shaped ticket', async () => {
    jest.useFakeTimers({ advanceTimers: true });
    const sp = await (await demoFetch('https://demo/api/v1/outpatient-clinical/patient-queue/service-points')).json();
    expect(sp.some((p: { code: string }) => p.code === 'CONSULT-1')).toBe(true);
    const doc = await (await demoFetch('https://demo/api/v1/hospital-operations/queues/doctor')).json();
    expect(doc.items.every((w: WorkItem) => w.queue === 'doctor')).toBe(true);
    const t = await (await demoFetch('https://demo/api/v1/outpatient-clinical/patient-queue/tickets')).json();
    const rows = sortQueue(t.items.map(normTicket), acuityByPatient(doc.items));
    expect(rows[0]!.ticket.id).toBe('t4');
    jest.useRealTimers();
  });
});
