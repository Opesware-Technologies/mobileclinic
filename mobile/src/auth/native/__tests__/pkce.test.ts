import { createHash, randomBytes } from 'node:crypto';
import { b64ToB64url, base64url } from '../pkce';

it('base64url encodes like the platform (no padding, URL-safe) at every length', () => {
  for (let n = 0; n < 40; n++) {
    const b = randomBytes(n);
    expect(base64url(Uint8Array.from(b))).toBe(b.toString('base64url'));
  }
  expect(base64url(new Uint8Array(32))).toMatch(/^[A-Za-z0-9_-]{43}$/); // 32 bytes -> 43-char verifier
});

it('S256 challenge: standard base64 digest (what expo-crypto returns) converted to base64url', () => {
  for (let i = 0; i < 20; i++) {
    const verifier = base64url(Uint8Array.from(randomBytes(32)));
    const d = createHash('sha256').update(verifier);
    expect(b64ToB64url(d.copy().digest('base64'))).toBe(d.digest('base64url'));
  }
});
