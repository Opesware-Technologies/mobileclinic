import { createApiClient } from '../src/api/client';
import { worklistApi, worklistPaths, type WorklistItem } from '../src/api/worklist';
import { createWriteQueue } from '../src/offline/queue';
import { submitOrQueue } from '../src/offline/submit';
import { DEMO_WORKLIST, worklistDemoRoutes } from '../src/worklist/demo';
import { orderItems, pendingCompletions, statusesFor, visible } from '../src/worklist/logic';
import { wlEn, wlFr, wlText } from '../src/worklist/strings';

function memQueue() {
  const store = new Map<string, string>();
  return createWriteQueue({ getItem: async (k) => store.get(k) ?? null, setItem: async (k, v) => { store.set(k, v); }, removeItem: async (k) => { store.delete(k); } });
}
const items = DEMO_WORKLIST as unknown as WorklistItem[];

describe('worklist', () => {
  it('EN and FR cover the same keys, none empty', () => {
    expect(Object.keys(wlFr).sort()).toEqual(Object.keys(wlEn).sort());
    for (const v of [...Object.values(wlEn), ...Object.values(wlFr)]) expect(v.trim()).not.toBe('');
    expect(wlText('fr', 'title')).toBe('Ma liste de travail');
  });

  it('segments map to server statuses and open items sort most urgent first', () => {
    expect(statusesFor('todo')).toEqual(['TODO']);
    expect(statusesFor('done')).toEqual(['DONE']);
    const todo = orderItems(items.filter((i) => i.status === 'TODO'), 'todo');
    expect(todo[0]!.priority).toBe('critical');
  });

  it('sends status filters and If-Match + Idempotency-Key on complete', async () => {
    const calls: { url: string; init: RequestInit }[] = [];
    const fetchFn = (async (url: string, init: RequestInit) => { calls.push({ url, init }); return new Response(JSON.stringify({ items: [], nextCursor: null }), { status: 200 }); }) as unknown as typeof fetch;
    const c = createApiClient({ baseUrl: 'https://x', fetchImpl: fetchFn, getAccessToken: async () => 't', refreshAccessToken: async () => null } as never);
    const wl = worklistApi(c);
    await wl.mine({ status: ['TODO', 'IN_PROGRESS'], priority: 'critical' });
    expect(calls[0]!.url).toContain('/api/v1/outpatient-clinical/worklist/mine?');
    expect(decodeURIComponent(calls[0]!.url)).toContain('status=TODO,IN_PROGRESS');
    await wl.complete('wl1', 3, 'k1', 'note');
    const h = calls[1]!.init.headers as Record<string, string>;
    expect(h['If-Match']).toBe('3');
    expect(h['Idempotency-Key']).toBe('k1');
  });

  it('offline complete is queued as worklist_complete with its If-Match, hidden from open segments, and replayed with it', async () => {
    const q = memQueue();
    await q.setOwner('u1');
    const out = await submitOrQueue({ online: false, queue: q, kind: 'worklist_complete', path: worklistPaths.complete('wl1'), body: { note: null }, idempotencyKey: 'k2', label: 'x',
      refId: 'wl1', ifMatch: 1, send: async () => { throw new Error('not online'); } });
    expect(out.kind).toBe('queued');
    const list = q.list();
    expect(list[0]!.kind).toBe('worklist_complete');
    expect(list[0]!.ifMatch).toBe(1);
    const pending = pendingCompletions(list);
    expect(visible(items, 'todo', pending).map((i) => i.id)).not.toContain('wl1');
    const sent: unknown[] = [];
    await q.replay(async (path, body, key, extra) => { sent.push({ path, key, extra }); });
    expect(sent).toEqual([{ path: '/api/v1/outpatient-clinical/worklist/mine/wl1/complete', key: 'k2', extra: { ifMatch: 1 } }]);
  });

  it('demo routes serve the list and the detail', () => {
    expect(worklistDemoRoutes.find(([re]) => re.test('/api/v1/outpatient-clinical/worklist/mine'))).toBeDefined();
    expect(worklistDemoRoutes[0]![0].test('/api/v1/outpatient-clinical/worklist/mine/wl1')).toBe(true);
  });
});
