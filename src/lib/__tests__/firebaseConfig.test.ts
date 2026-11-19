/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Firebase is optional: Keycloak (self-hosted) builds never load the SDK. Opes Health Systems
 */
import { afterEach, describe, expect, it } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { setApiAuthMode } from '../../api/idTokenProvider';
import { firebaseEnabled, firebaseIdTokenOrNull, loadFirebase } from '../firebaseConfig';

afterEach(() => setApiAuthMode(null));

describe('optional Firebase', () => {
  it('is disabled in keycloak mode: no SDK load, no token', async () => {
    setApiAuthMode('keycloak');
    expect(firebaseEnabled()).toBe(false);
    expect(loadFirebase()).toBeNull();
    await expect(firebaseIdTokenOrNull()).resolves.toBeNull();
  });

  it('only firebaseConfig.ts / firebaseLogin.ts may import lib/firebase.ts or the firebase SDK (keeps it out of the main bundle)', () => {
    const root = join(__dirname, '..', '..');
    const offenders: string[] = [];
    const walk = (dir: string) => {
      for (const name of readdirSync(dir)) {
        const p = join(dir, name);
        if (statSync(p).isDirectory()) { if (name !== '__tests__') walk(p); continue; }
        if (!/\.(ts|tsx)$/.test(name)) continue;
        const rel = p.slice(root.length + 1).replace(/\\/g, '/');
        if (['lib/firebase.ts', 'lib/firebaseLogin.ts', 'lib/firebase-admin.ts', 'middleware/auth.ts'].includes(rel)) continue;
        const src = readFileSync(p, 'utf8');
        if (/from\s+['"]firebase\/|from\s+['"][./]*(lib\/)?firebase(\.ts)?['"]/.test(src)) offenders.push(rel);
      }
    };
    walk(root);
    expect(offenders).toEqual([]);
  });
});
