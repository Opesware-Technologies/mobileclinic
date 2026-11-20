import { createApiClient } from '../src/api/client';
import { messagingApi, messagingPaths, type ChatMessage } from '../src/messaging/api';
import { awaitingMyAck, canSend, effectivePriority, mergeMessages, missingFields, pollMs, requiresAck, systemText, breakGlassPurposeOk } from '../src/messaging/logic';
import { itemLabel, msgEn, msgFr, msgText } from '../src/messaging/strings';
import { createWriteQueue } from '../src/offline/queue';
import { submitOrQueue } from '../src/offline/submit';

const msg = (o: Partial<ChatMessage>): ChatMessage => ({
  id: 'm', conversationId: 'c', seq: 1, senderActor: 'a', senderName: 'A (synthetic)', kind: 'user', body: 'x', priority: 'routine', template: null, fields: null,
  requiresAck: false, sentAt: '2026-11-20T10:00:00Z', mine: false, readCount: 0, acks: [], myReadAt: null, myAckAt: null, escalated: false, chartedNoteId: null, chartedAt: null, items: [], ...o,
});

describe('secure messaging logic', () => {
  it('requires acknowledgement for urgent, STAT and consult requests only', () => {
    expect(requiresAck('routine', null)).toBe(false);
    expect(requiresAck('urgent', null)).toBe(true);
    expect(requiresAck('stat', 'sbar')).toBe(true);
    expect(requiresAck('routine', 'consult_request')).toBe(true);
  });

  it('a consult urgency raises but never lowers the priority', () => {
    expect(effectivePriority('routine', 'consult_request', { urgency: 'stat' })).toBe('stat');
    expect(effectivePriority('stat', 'consult_request', { urgency: 'routine' })).toBe('stat');
    expect(effectivePriority('routine', 'sbar', { urgency: 'stat' })).toBe('routine');
  });

  it('validates template required fields and the send button', () => {
    expect(missingFields('sbar', { situation: 's' })).toEqual(['recommendation']);
    expect(canSend('', 'sbar', { situation: 's', recommendation: 'r' }, 0)).toBe(true);
    expect(canSend('  ', null, {}, 0)).toBe(false);
    expect(canSend('', null, {}, 1)).toBe(true);
  });

  it('flags messages awaiting MY acknowledgement only', () => {
    expect(awaitingMyAck(msg({ requiresAck: true }))).toBe(true);
    expect(awaitingMyAck(msg({ requiresAck: true, mine: true }))).toBe(false);
    expect(awaitingMyAck(msg({ requiresAck: true, myAckAt: '2026-11-20T10:01:00Z' }))).toBe(false);
    expect(awaitingMyAck(msg({ requiresAck: true, kind: 'system' }))).toBe(false);
  });

  it('merges overlapping polling pages oldest first without duplicates', () => {
    const out = mergeMessages([msg({ id: 'b', seq: 2 }), msg({ id: 'a', seq: 1 })], [msg({ id: 'c', seq: 3 }), msg({ id: 'b', seq: 2, readCount: 1 })]);
    expect(out.map((m) => m.id)).toEqual(['a', 'b', 'c']);
    expect(out[1]!.readCount).toBe(1);
  });

  it('parses escalation system messages and polls faster with urgent traffic', () => {
    expect(systemText('escalated:Dr On-call (synthetic)')).toEqual({ kind: 'escalated', name: 'Dr On-call (synthetic)' });
    expect(systemText('other')).toBeNull();
    expect(systemText('break_glass:Nurse (synthetic)')).toEqual({ kind: 'break_glass', name: 'Nurse (synthetic)' });
    expect(breakGlassPurposeOk('short')).toBe(false);
    expect(breakGlassPurposeOk('Synthetic: arrest call, team unreachable')).toBe(true);
    expect(pollMs(true, true)).toBeLessThan(pollMs(true, false));
    expect(pollMs(false, false)).toBeGreaterThan(pollMs(true, false));
  });

  it('has every string in EN and FR and never names an unknown item type', () => {
    expect(Object.keys(msgFr).sort()).toEqual(Object.keys(msgEn).sort());
    for (const k of Object.keys(msgEn) as (keyof typeof msgEn)[]) expect(msgFr[k].length).toBeGreaterThan(0);
    expect(itemLabel('fr', 'lab_result')).toBe('Résultat de laboratoire');
    expect(itemLabel('en', 'secret_kind')).toBe('Clinical item');
    expect(msgText('en', 'ackedBy', { name: 'X', time: '10:00' })).toBe('Acknowledged by X at 10:00');
    expect(msgText('fr', 'notCleared')).toContain('habilité');
  });
});

describe('messaging API', () => {
  it('polls with If-None-Match and returns the cached body on 304', async () => {
    const seen: (string | undefined)[] = [];
    let n = 0;
    const c = createApiClient({ baseUrl: '', getAccessToken: async () => 'AT', refreshAccessToken: async () => null,
      fetchImpl: (async (_u: string, i: RequestInit) => {
        seen.push((i.headers as Record<string, string>)['If-None-Match']);
        n++;
        return n === 1 ? new Response(JSON.stringify({ items: [], nextCursor: null, totalUnread: 2 }), { status: 200, headers: { ETag: '"abc"' } }) : new Response(null, { status: 304, headers: { ETag: '"abc"' } });
      }) as unknown as typeof fetch });
    const m = messagingApi(c);
    expect((await m.conversations()).totalUnread).toBe(2);
    expect((await m.conversations()).totalUnread).toBe(2);
    expect(seen).toEqual([undefined, '"abc"']);
  });

  it('sends quoted items as references only and uses an Idempotency-Key', async () => {
    const calls: [string, RequestInit][] = [];
    const c = createApiClient({ baseUrl: '', getAccessToken: async () => 'AT', refreshAccessToken: async () => null,
      fetchImpl: (async (u: string, i: RequestInit) => { calls.push([u, i]); return new Response(JSON.stringify({ id: 'm1' }), { status: 201 }); }) as unknown as typeof fetch });
    await messagingApi(c).send('c1', { body: 'see', priority: 'urgent', items: [{ type: 'lab_result', id: 'lab1' }] }, 'k-1');
    expect(calls[0]![0]).toBe(messagingPaths.messages('c1'));
    expect((calls[0]![1].headers as Record<string, string>)['Idempotency-Key']).toBe('k-1');
    expect(JSON.parse(String(calls[0]![1].body)).items).toEqual([{ type: 'lab_result', id: 'lab1' }]);
  });

  it('queues a message offline with its Idempotency-Key for replay', async () => {
    const store = new Map<string, string>();
    const q = createWriteQueue({ getItem: async (k) => store.get(k) ?? null, setItem: async (k, v) => { store.set(k, v); }, removeItem: async (k) => { store.delete(k); } });
    await q.setOwner('u1');
    const out = await submitOrQueue({ online: false, queue: q, kind: 'message_send', path: messagingPaths.messages('c1'), body: { body: 'x', priority: 'routine' }, idempotencyKey: 'k-9', label: 'Secure message',
      send: async () => { throw new Error('not called'); } });
    expect(out.kind).toBe('queued');
    expect(q.list()[0]).toMatchObject({ kind: 'message_send', idempotencyKey: 'k-9' });
  });
});
