/** Mobile security audit: S-01 (wipe on every session end, queue kept per user), S-02 (lock-screen switch user revokes), S-04, low (CSPRNG ids). */
import { randomBytes } from 'crypto';
import { createSession, K_REFRESH, type SecureStoreLike, type TokenSet } from '../src/auth/session';
import { createSessionGuard, queueEntry, queueKeyName } from '../src/auth/sessionGuard';
import { applyCapturePolicy, captureAllowed, privacyCover } from '../src/auth/privacy';
import { secureUuid, uuidFromBytes } from '../src/auth/random';
import { createEncryptedStorage, K_DATA_KEY } from '../src/offline/encryptedStorage';
import { createWriteQueue } from '../src/offline/queue';
import { unregisterPush, K_DEVICE_ID } from '../src/push';
import { jwt } from '../test-utils/helpers';

const rnd = (n: number) => new Uint8Array(randomBytes(n));
function rawStore() {
  const m = new Map<string, string>();
  return { m, getItem: async (k: string) => m.get(k) ?? null, setItem: async (k: string, v: string) => { m.set(k, v); }, removeItem: async (k: string) => { m.delete(k); },
    getAllKeys: async () => [...m.keys()], multiRemove: async (ks: string[]) => { ks.forEach((k) => m.delete(k)); } };
}
function secure(canBio = true) {
  const m = new Map<string, string>();
  const s: SecureStoreLike & { m: Map<string, string> } = {
    m, getItemAsync: async (k) => m.get(k) ?? null, setItemAsync: async (k, v) => { m.set(k, v); }, deleteItemAsync: async (k) => { m.delete(k); },
    canUseBiometricAuthentication: () => canBio,
  };
  return s;
}
const tok = (sub: string, n = 1): TokenSet => ({ accessToken: jwt({ sub, name: sub, realm_access: { roles: ['triage_nurse'] }, n }), refreshToken: `rt-${sub}-${n}`, idToken: null, expiresAt: Date.now() + 300_000 });

/** The production wiring in miniature: session + guard + encrypted cache + per-user encrypted queue. */
function device() {
  const raw = rawStore();
  const keys = secure();
  const cache = createEncryptedStorage(raw, keys, rnd, { prefix: 'mb.cache' });
  const qs = createEncryptedStorage(raw, keys, rnd, { prefix: 'mb.queue.', keyFor: queueKeyName });
  const queue = createWriteQueue(qs.storage);
  const memory = new Map<string, string>();
  const revoked: string[] = [];
  const calls: string[] = [];
  let n = 1;
  const session = createSession({
    store: keys, biometric: { available: async () => true, authenticate: async () => true },
    tokens: { refresh: async (rt) => { calls.push(`refresh:${rt}`); const sub = rt.split('-')[1]!; return tok(sub, ++n); }, revoke: async (t) => { revoked.push(t); } },
  });
  const guard = createSessionGuard({ clearMemory: () => memory.clear(), wipeCache: async () => { await cache.wipe(); } });
  session.subscribe(() => { guard.onChange(session.getStatus(), session.getUser()?.subject ?? null); });
  return { raw, keys, cache, qs, queue, memory, session, guard, revoked, calls };
}

describe('S-01 session end wipes patient data', () => {
  it('user A -> lock -> user B: B never sees A\'s cached data (memory, disk, key)', async () => {
    const d = device();
    await d.session.init();
    await d.session.completeLogin(tok('alice'));
    d.memory.set('patient', 'Synthetic Patient A');
    await d.cache.storage.setItem('mb.cache', '{"patient":"Synthetic Patient A"}');
    d.session.lock(); // biometrics off -> signedOut
    await d.guard.settled();
    expect(d.memory.size).toBe(0);
    expect(d.raw.m.has('mb.cache')).toBe(false);
    expect(d.keys.m.has(K_DATA_KEY)).toBe(false);
    await d.session.completeLogin(tok('bob'));
    expect(await d.cache.storage.getItem('mb.cache')).toBeNull();
  });

  it('wipes on biometric lock, on refresh failure and on cold start too', async () => {
    const wipes: string[] = [];
    const g = createSessionGuard({ clearMemory: () => wipes.push('mem'), wipeCache: async () => { wipes.push('disk'); } });
    await g.onChange('locked', null); // cold start with biometrics
    expect(wipes).toEqual(['mem', 'disk']);
    await g.onChange('signedIn', 'a');
    await g.onChange('locked', null);
    await g.onChange('signedIn', 'a');
    await g.onChange('signedOut', null); // refresh failure path
    expect(wipes.filter((w) => w === 'disk')).toHaveLength(3);
    await g.onChange('signedIn', 'b'); // different subject: wipe before B's queries
    expect(wipes.filter((w) => w === 'disk')).toHaveLength(4);
  });

  it('a refresh failure signs out and the guard wipes', async () => {
    const d = device();
    const s = createSession({ store: d.keys, biometric: { available: async () => true, authenticate: async () => true },
      tokens: { refresh: async () => { throw new Error('400'); }, revoke: async () => undefined }, now: () => Date.now() + 10_000_000 });
    const g = createSessionGuard({ clearMemory: () => d.memory.clear(), wipeCache: () => d.cache.wipe() });
    s.subscribe(() => { g.onChange(s.getStatus(), s.getUser()?.subject ?? null); });
    await s.completeLogin(tok('alice'));
    await d.cache.storage.setItem('mb.cache', 'x');
    expect(await s.getAccessToken()).toBeNull();
    await g.settled();
    expect(s.getStatus()).toBe('signedOut');
    expect(d.raw.m.has('mb.cache')).toBe(false);
  });

  it('unsynced clinical writes survive the wipe, encrypted per user, and only an explicit discard destroys them', async () => {
    const d = device();
    await d.session.completeLogin(tok('alice'));
    await d.queue.setOwner('alice');
    await d.queue.enqueue({ kind: 'triage', path: '/api/v1/x', body: { pulse: 80 }, idempotencyKey: 'k1', label: 'Vitals' });
    d.session.lock();
    await d.guard.settled();
    await d.queue.setOwner(null);
    expect(d.raw.m.has(queueEntry('alice'))).toBe(true);
    expect(d.raw.m.get(queueEntry('alice'))).not.toContain('pulse'); // still ciphertext
    expect(d.keys.m.has(queueKeyName(queueEntry('alice')))).toBe(true);
    // another user signs in and out on the same device: alice's queue is untouched and bob cannot load it
    await d.session.completeLogin(tok('bob'));
    await d.queue.setOwner('bob');
    expect(d.queue.list()).toHaveLength(0);
    await d.session.logout();
    await d.guard.settled();
    await d.queue.setOwner('alice');
    expect(d.queue.list()).toHaveLength(1);
    // explicit discard: entry and alice's key are destroyed (crypto-shred)
    const leaked = d.raw.m.get(queueEntry('alice'))!;
    await d.queue.setOwner(null);
    await d.qs.forget(queueEntry('alice'));
    expect(d.keys.m.has(queueKeyName(queueEntry('alice')))).toBe(false);
    d.raw.m.set(queueEntry('alice'), leaked);
    expect(await d.qs.storage.getItem(queueEntry('alice'))).toBeNull();
  });
});

describe('S-02 switch user from the lock screen', () => {
  it('releases the refresh token with biometrics, unregisters push with a fresh token, then revokes the rotated token', async () => {
    const d = device();
    await d.session.init();
    await d.session.completeLogin(tok('alice'));
    await d.session.setBiometric(true);
    d.session.lock();
    expect(d.session.getStatus()).toBe('locked');
    const seen: (string | null)[] = [];
    const out = await d.session.endLockedSession(async () => { seen.push(await d.session.getAccessToken()); });
    expect(out).toBe('revoked');
    expect(seen[0]).toBeTruthy(); // authenticated call (push removal) possible while ending the session
    expect(d.revoked).toEqual(['rt-alice-2']); // the ROTATED token is revoked (ends the Keycloak session)
    expect(d.session.getStatus()).toBe('signedOut');
    expect(d.keys.m.has(K_REFRESH)).toBe(false);
    expect(d.session.getPrefs()).toMatchObject({ biometricEnabled: false, lastUserName: null, lastSubject: null });
  });

  it('cancelled prompt: ends locally, never leaves the user signed in', async () => {
    const keys = secure(false);
    const s = createSession({ store: keys, biometric: { available: async () => true, authenticate: async () => false },
      tokens: { refresh: jest.fn(), revoke: jest.fn() } });
    await s.completeLogin(tok('alice'));
    await keys.setItemAsync('mb.prefs', JSON.stringify({ biometricEnabled: true }));
    await s.init();
    keys.m.set(K_REFRESH, 'rt-alice-1');
    expect(await s.endLockedSession()).toBe('local');
    expect(s.getStatus()).toBe('signedOut');
    expect(keys.m.has(K_REFRESH)).toBe(false);
  });

  it('push is always unregistered: server removal when a session exists, local OS token invalidation always', async () => {
    const store = secure();
    store.m.set(K_DEVICE_ID, 'dev-1');
    const ep = { registerPushDevice: jest.fn(), removePushDevice: jest.fn(async () => undefined) };
    const local = jest.fn(async () => undefined);
    await unregisterPush({ ep, store, local });
    expect(ep.removePushDevice).toHaveBeenCalledWith('dev-1');
    await unregisterPush({ ep, store, local, server: false });
    expect(ep.removePushDevice).toHaveBeenCalledTimes(1);
    expect(local).toHaveBeenCalledTimes(2);
  });
});

describe('S-04 screen privacy', () => {
  it('prevents capture everywhere except the allow-list (default deny)', async () => {
    expect(captureAllowed(['login'])).toBe(true);
    expect(captureAllowed(['(staff)', 'patient'])).toBe(false);
    expect(captureAllowed(['(patient)', '(tabs)'])).toBe(false);
    expect(captureAllowed(['sync'])).toBe(false);
    expect(captureAllowed(['some-new-screen'])).toBe(false);
    expect(captureAllowed([])).toBe(false);
    const sc = { preventScreenCaptureAsync: jest.fn(async () => undefined), allowScreenCaptureAsync: jest.fn(async () => undefined) };
    expect(await applyCapturePolicy(sc, ['(staff)'])).toBe('prevented');
    expect(await applyCapturePolicy(sc, ['about'])).toBe('allowed');
    const broken = { preventScreenCaptureAsync: async () => { throw new Error('web'); }, allowScreenCaptureAsync: async () => undefined };
    expect(await applyCapturePolicy(broken, ['(staff)'])).toBe('prevented');
  });

  it('covers the app switcher snapshot as soon as the app is inactive (iOS) or backgrounded', () => {
    expect(privacyCover('inactive')).toBe(true);
    expect(privacyCover('background')).toBe(true);
    expect(privacyCover('active')).toBe(false);
  });
});

describe('Low: CSPRNG identifiers', () => {
  it('Idempotency-Keys / device ids are v4 UUIDs from secure random bytes, never Math.random', () => {
    const spy = jest.spyOn(Math, 'random');
    const id = secureUuid(rnd);
    expect(id).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(uuidFromBytes(new Uint8Array(16).fill(0xff))).toBe('ffffffff-ffff-4fff-bfff-ffffffffffff');
    expect(() => uuidFromBytes(new Uint8Array(8))).toThrow();
    expect(new Set(Array.from({ length: 200 }, () => secureUuid(rnd))).size).toBe(200);
    expect(spy).not.toHaveBeenCalled();
    spy.mockRestore();
  });
});
