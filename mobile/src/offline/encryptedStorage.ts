/**
 * Encryption at rest for everything the app keeps in AsyncStorage (persisted query cache = patient data; offline write queue).
 * AES-256-GCM (@noble/ciphers, audited pure JS: Hermes has no WebCrypto) with a random per-install 256-bit key held in
 * expo-secure-store (Keychain / Keystore, this device only). Each value: base64(nonce[12] || ciphertext+tag), with the storage
 * key name as associated data so a blob cannot be moved to another key. A value that does not decrypt (tampered, or written
 * under a wiped key) reads as absent and is removed. wipe() deletes the key and every stored value: old blobs become unreadable.
 */
import { gcm } from '@noble/ciphers/aes.js';
import type { KeyValueStorage } from './queue';

export interface KeyStore {
  getItemAsync(key: string): Promise<string | null>;
  setItemAsync(key: string, value: string): Promise<void>;
  deleteItemAsync(key: string): Promise<void>;
}
export interface RawStorage extends KeyValueStorage {
  getAllKeys(): Promise<readonly string[]>;
  multiRemove(keys: string[]): Promise<void>;
}

export const K_DATA_KEY = 'mb.datakey';
/** Prefix of every encrypted entry; wipe() removes all of them. */
export const DATA_PREFIX = 'mb.';

const B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
export function toB64(b: Uint8Array): string {
  let s = '';
  for (let i = 0; i < b.length; i += 3) {
    const n = (b[i]! << 16) | ((b[i + 1] ?? 0) << 8) | (b[i + 2] ?? 0);
    s += B64[(n >> 18) & 63]! + B64[(n >> 12) & 63]! + (i + 1 < b.length ? B64[(n >> 6) & 63]! : '=') + (i + 2 < b.length ? B64[n & 63]! : '=');
  }
  return s;
}
export function fromB64(s: string): Uint8Array {
  const clean = s.replace(/=+$/, '');
  const out: number[] = [];
  let buf = 0;
  let bits = 0;
  for (const ch of clean) {
    const v = B64.indexOf(ch);
    if (v < 0) throw new Error('bad base64');
    buf = (buf << 6) | v;
    bits += 6;
    if (bits >= 8) { bits -= 8; out.push((buf >> bits) & 0xff); }
  }
  return Uint8Array.from(out);
}
const utf8 = (s: string) => new TextEncoder().encode(s);
const fromUtf8 = (b: Uint8Array) => new TextDecoder().decode(b);

export function createEncryptedStorage(raw: RawStorage, keys: KeyStore, random: (n: number) => Uint8Array) {
  let key: Promise<Uint8Array> | null = null;

  function dataKey(): Promise<Uint8Array> {
    if (!key) {
      key = (async () => {
        const existing = await keys.getItemAsync(K_DATA_KEY);
        if (existing) return fromB64(existing);
        const k = random(32);
        await keys.setItemAsync(K_DATA_KEY, toB64(k));
        return k;
      })().catch((e) => { key = null; throw e; });
    }
    return key;
  }

  const storage: KeyValueStorage = {
    async setItem(name, value) {
      const nonce = random(12);
      const ct = gcm(await dataKey(), nonce, utf8(name)).encrypt(utf8(value));
      const blob = new Uint8Array(12 + ct.length);
      blob.set(nonce, 0);
      blob.set(ct, 12);
      await raw.setItem(name, toB64(blob));
    },
    async getItem(name) {
      const stored = await raw.getItem(name);
      if (stored == null) return null;
      try {
        const blob = fromB64(stored);
        return fromUtf8(gcm(await dataKey(), blob.subarray(0, 12), utf8(name)).decrypt(blob.subarray(12)));
      } catch {
        await raw.removeItem(name); // undecryptable: tampered, plaintext from an older build, or written under a wiped key
        return null;
      }
    },
    removeItem: (name) => raw.removeItem(name),
  };

  return {
    storage,
    /** Sign-out / switch user: destroy the key and every app entry. */
    async wipe() {
      key = null;
      await keys.deleteItemAsync(K_DATA_KEY);
      const all = await raw.getAllKeys();
      const ours = all.filter((k) => k.startsWith(DATA_PREFIX));
      if (ours.length) await raw.multiRemove(ours);
    },
  };
}
export type EncryptedStorage = ReturnType<typeof createEncryptedStorage>;
