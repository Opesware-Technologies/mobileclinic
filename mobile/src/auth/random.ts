/** Cryptographically secure identifiers (Idempotency-Keys, per-install device id). No Math.random fallback: fail closed. */
import { getRandomBytes } from 'expo-crypto';

/** RFC 9562 version-4 UUID from 16 CSPRNG bytes. */
export function uuidFromBytes(b: Uint8Array): string {
  if (b.length < 16) throw new Error('need 16 random bytes');
  const x = Uint8Array.from(b.subarray(0, 16));
  x[6] = (x[6]! & 0x0f) | 0x40;
  x[8] = (x[8]! & 0x3f) | 0x80;
  const h = Array.from(x, (n) => n.toString(16).padStart(2, '0')).join('');
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
}

export function secureUuid(random: (n: number) => Uint8Array = getRandomBytes): string {
  return uuidFromBytes(random(16));
}
