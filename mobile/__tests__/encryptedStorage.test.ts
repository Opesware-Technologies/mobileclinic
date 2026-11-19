import { randomBytes } from 'crypto';
import { createEncryptedStorage, K_DATA_KEY } from '../src/offline/encryptedStorage';
import { createWriteQueue } from '../src/offline/queue';

function rawStore() {
  const m = new Map<string, string>();
  return {
    m,
    getItem: async (k: string) => m.get(k) ?? null,
    setItem: async (k: string, v: string) => { m.set(k, v); },
    removeItem: async (k: string) => { m.delete(k); },
    getAllKeys: async () => [...m.keys()],
    multiRemove: async (ks: string[]) => { ks.forEach((k) => m.delete(k)); },
  };
}
function keyStore() {
  const m = new Map<string, string>();
  return { m, getItemAsync: async (k: string) => m.get(k) ?? null, setItemAsync: async (k: string, v: string) => { m.set(k, v); }, deleteItemAsync: async (k: string) => { m.delete(k); } };
}
const rnd = (n: number) => new Uint8Array(randomBytes(n));
const PHI = JSON.stringify({ fullName: 'Amina Test', knownAllergies: ['Penicillin'] });

describe('encrypted storage at rest', () => {
  it('round-trips while AsyncStorage only ever holds ciphertext', async () => {
    const raw = rawStore(); const keys = keyStore();
    const enc = createEncryptedStorage(raw, keys, rnd);
    await enc.storage.setItem('mb.cache', PHI);
    const stored = raw.m.get('mb.cache')!;
    expect(stored).not.toContain('Amina');
    expect(stored).not.toContain('Penicillin');
    expect(await enc.storage.getItem('mb.cache')).toBe(PHI);
    expect(keys.m.get(K_DATA_KEY)).toBeDefined(); // 256-bit key lives in SecureStore, not AsyncStorage
    expect([...raw.m.values()].join()).not.toContain(keys.m.get(K_DATA_KEY)!);
  });

  it('uses a fresh nonce per write', async () => {
    const raw = rawStore();
    const enc = createEncryptedStorage(raw, keyStore(), rnd);
    await enc.storage.setItem('mb.a', 'same'); const a = raw.m.get('mb.a');
    await enc.storage.setItem('mb.a', 'same');
    expect(raw.m.get('mb.a')).not.toBe(a);
  });

  it('rejects tampered or moved blobs (GCM tag + key name as AAD) and drops them', async () => {
    const raw = rawStore();
    const enc = createEncryptedStorage(raw, keyStore(), rnd);
    await enc.storage.setItem('mb.queue.u1', 'x');
    raw.m.set('mb.queue.u2', raw.m.get('mb.queue.u1')!); // moved to another user's key
    expect(await enc.storage.getItem('mb.queue.u2')).toBeNull();
    expect(raw.m.has('mb.queue.u2')).toBe(false);
    const b = raw.m.get('mb.queue.u1')!;
    raw.m.set('mb.queue.u1', b.slice(0, 20) + (b[20] === 'A' ? 'B' : 'A') + b.slice(21)); // flip ciphertext bits
    expect(await enc.storage.getItem('mb.queue.u1')).toBeNull();
  });

  it('the key persists across app restarts (same SecureStore)', async () => {
    const raw = rawStore(); const keys = keyStore();
    await createEncryptedStorage(raw, keys, rnd).storage.setItem('mb.cache', PHI);
    expect(await createEncryptedStorage(raw, keys, rnd).storage.getItem('mb.cache')).toBe(PHI);
  });

  it('wipe on sign-out destroys the key and every app entry; old blobs are unreadable', async () => {
    const raw = rawStore(); const keys = keyStore();
    const enc = createEncryptedStorage(raw, keys, rnd);
    await enc.storage.setItem('mb.cache', PHI);
    await enc.storage.setItem('mb.queue.u1', '[]');
    raw.m.set('other-lib', 'kept');
    const leaked = raw.m.get('mb.cache')!;
    await enc.wipe();
    expect(keys.m.has(K_DATA_KEY)).toBe(false);
    expect([...raw.m.keys()]).toEqual(['other-lib']);
    raw.m.set('mb.cache', leaked); // a copy taken before the wipe
    expect(await enc.storage.getItem('mb.cache')).toBeNull();
    expect(keys.m.get(K_DATA_KEY)).toBeDefined(); // a new key was generated
  });

  it('the offline write queue is encrypted too', async () => {
    const raw = rawStore();
    const enc = createEncryptedStorage(raw, keyStore(), rnd);
    const q = createWriteQueue(enc.storage);
    await q.setOwner('nurse-a');
    await q.enqueue({ kind: 'triage', path: '/p', body: { patientId: 'p1', reasonForVisit: 'Fever' }, idempotencyKey: 'k1', label: 'Vitals' });
    expect(raw.m.get('mb.queue.nurse-a')).not.toContain('Fever');
    const q2 = createWriteQueue(enc.storage);
    await q2.setOwner('nurse-a');
    expect(q2.list()[0]).toMatchObject({ idempotencyKey: 'k1', body: { reasonForVisit: 'Fever' } });
  });
});
