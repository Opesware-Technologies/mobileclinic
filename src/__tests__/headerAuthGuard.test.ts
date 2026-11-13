import { describe, it, expect, afterEach } from 'vitest';
import { isHeaderAuthAllowed } from '../middleware/auth.ts';

const keys = ['NODE_ENV', 'ALLOW_HEADER_AUTH', 'STRICT_FIREBASE_AUTH'] as const;
const saved: Record<string, string | undefined> = {};
keys.forEach((k) => (saved[k] = process.env[k]));

afterEach(() => {
  keys.forEach((k) => {
    if (saved[k] === undefined) delete process.env[k];
    else process.env[k] = saved[k];
  });
});

describe('isHeaderAuthAllowed', () => {
  it('is never allowed in production, even with ALLOW_HEADER_AUTH=true', () => {
    delete process.env.STRICT_FIREBASE_AUTH;
    process.env.NODE_ENV = 'production';
    process.env.ALLOW_HEADER_AUTH = 'true';
    expect(isHeaderAuthAllowed()).toBe(false);
  });
  it('is disabled by STRICT_FIREBASE_AUTH', () => {
    process.env.NODE_ENV = 'development';
    process.env.ALLOW_HEADER_AUTH = 'true';
    process.env.STRICT_FIREBASE_AUTH = 'true';
    expect(isHeaderAuthAllowed()).toBe(false);
  });
  it('is allowed outside production (demo/training)', () => {
    delete process.env.STRICT_FIREBASE_AUTH;
    process.env.NODE_ENV = 'development';
    delete process.env.ALLOW_HEADER_AUTH;
    expect(isHeaderAuthAllowed()).toBe(true);
  });
});
