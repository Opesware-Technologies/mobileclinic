import fs from 'fs';
import path from 'path';
import { createApiClient } from '../src/api/client';
import { createSession, type SecureStoreLike, type TokenSet } from '../src/auth/session';
import { facilityLabel, headerFacility, shellApi, shellPaths } from '../src/shell/api';
import { shellRoute, type GateInput } from '../src/shell/gate';
import { LICENCES } from '../src/shell/licences';
import { hasOnboarded, markOnboarded, onboardingKey, SLIDES } from '../src/shell/onboarding';
import { sen, sfr, shellT } from '../src/shell/strings';
import { problemReport, scrub } from '../src/shell/support';
import { appStateFor, compareVersions, parseAppConfig } from '../src/shell/version';
import { jwt } from '../test-utils/helpers';

const cfg = (o: Partial<ReturnType<typeof parseAppConfig> & object> = {}) => ({ minVersion: '1.0.0', latestVersion: '1.0.0', maintenance: false, maintenanceMessage: null, storeUrlIos: null, storeUrlAndroid: null, ...o });

describe('maintenance and force update', () => {
  it('compares dotted versions numerically', () => {
    expect(compareVersions('1.2', '1.2.0')).toBe(0);
    expect(compareVersions('1.10.0', '1.9.9')).toBe(1);
    expect(compareVersions('0.9', '1.0')).toBe(-1);
  });
  it('maps the server config to an app state; unknown config never blocks', () => {
    expect(appStateFor(null, '1.0.0')).toBe('ok');
    expect(appStateFor(cfg({ minVersion: '1.2.0', latestVersion: '1.3.0' }), '1.1.9')).toBe('updateRequired');
    expect(appStateFor(cfg({ latestVersion: '1.3.0' }), '1.1.9')).toBe('updateAvailable');
    expect(appStateFor(cfg({ maintenance: true, minVersion: '9.0.0' }), '1.0.0')).toBe('maintenance');
    expect(appStateFor(cfg(), '1.0.0')).toBe('ok');
  });
  it('parses loosely and drops malformed versions', () => {
    expect(parseAppConfig('nope')).toBeNull();
    const c = parseAppConfig({ minVersion: 'x.y', latestVersion: '2.0', maintenance: 'yes', maintenanceMessage: { fr: 'Maintenance' } })!;
    expect(c).toMatchObject({ minVersion: '', latestVersion: '2.0', maintenance: false, maintenanceMessage: { fr: 'Maintenance' } });
    expect(appStateFor(c, '1.0.0')).toBe('updateAvailable');
  });
});

describe('root gate (shell routing)', () => {
  const base: GateInput = { status: 'signedIn', top: '(staff)', appState: 'ok', endReason: null, consent: 'ok', onboarded: true, supportedExperience: true };
  it('maintenance and required update block everything except help', () => {
    expect(shellRoute({ ...base, appState: 'maintenance' })).toBe('/maintenance');
    expect(shellRoute({ ...base, appState: 'maintenance', top: 'help' })).toBeNull();
    expect(shellRoute({ ...base, status: 'signedOut', top: 'login', appState: 'updateRequired' })).toBe('/update');
    expect(shellRoute({ ...base, top: 'maintenance' })).toBe('/');   // maintenance over
  });
  it('an implicit session end shows the session-expired screen, an explicit sign-out does not', () => {
    expect(shellRoute({ ...base, status: 'signedOut', top: '(staff)', endReason: 'expired' })).toBe('/session-expired');
    expect(shellRoute({ ...base, status: 'signedOut', top: 'session-expired', endReason: 'expired' })).toBeNull();
    expect(shellRoute({ ...base, status: 'signedOut', top: '(staff)', endReason: null })).toBeNull();
  });
  it('consent before onboarding, onboarding once', () => {
    expect(shellRoute({ ...base, consent: 'needed' })).toBe('/consent');
    expect(shellRoute({ ...base, consent: 'needed', top: 'consent' })).toBeNull();
    expect(shellRoute({ ...base, consent: 'needed', onboarded: false })).toBe('/consent');
    expect(shellRoute({ ...base, onboarded: false })).toBe('/onboarding');
    expect(shellRoute({ ...base, onboarded: null })).toBeNull();
    expect(shellRoute({ ...base, consent: 'unknown', onboarded: false })).toBeNull();   // offline: never trap the user
    expect(shellRoute({ ...base, supportedExperience: false, consent: 'needed' })).toBeNull();
  });
});

describe('onboarding', () => {
  it('has three slides per audience with EN and FR text', () => {
    for (const a of ['staff', 'patient'] as const) {
      expect(SLIDES[a]).toHaveLength(3);
      for (const s of SLIDES[a]) { expect(sfr[s.title]).toBeTruthy(); expect(sen[s.body]).toBeTruthy(); }
    }
  });
  it('remembers per audience and never traps the user on storage failure', async () => {
    const m = new Map<string, string>();
    const kv = { getItem: async (k: string) => m.get(k) ?? null, setItem: async (k: string, v: string) => { m.set(k, v); } };
    expect(await hasOnboarded(kv, 'staff')).toBe(false);
    await markOnboarded(kv, 'staff');
    expect(await hasOnboarded(kv, 'staff')).toBe(true);
    expect(await hasOnboarded(kv, 'patient')).toBe(false);
    expect(m.has(onboardingKey('staff'))).toBe(true);
    expect(await hasOnboarded({ getItem: async () => { throw new Error('x'); }, setItem: async () => undefined }, 'patient')).toBe(true);
  });
});

describe('strings', () => {
  it('every shell key has a non-empty FR translation and placeholders match', () => {
    for (const k of Object.keys(sen) as (keyof typeof sen)[]) {
      expect(sfr[k]?.trim()).toBeTruthy();
      expect((sfr[k].match(/\{\w+\}/g) ?? []).sort()).toEqual((sen[k].match(/\{\w+\}/g) ?? []).sort());
    }
    expect(shellT('fr', 'stepOf', { n: 1, total: 3 })).toBe('Étape 1 sur 3');
  });
});

describe('facility switcher', () => {
  const names = [{ facilityId: 'F1', name: 'North Clinic' }, { facilityId: 'F2', name: 'South Clinic' }];
  it('shows the facility NAME, never the code when a name is known', () => {
    expect(facilityLabel('F1', names, 'All')).toBe('North Clinic');
    expect(facilityLabel('F9', names, 'All')).toBe('F9');
    expect(facilityLabel(null, names, 'All')).toBe('All');
    expect(headerFacility(null, ['F1'], names)).toBe('North Clinic');
    expect(headerFacility(null, ['F1', 'F2'], names)).toBeNull();
    expect(headerFacility('F2', ['F1', 'F2'], names)).toBe('South Clinic');
    expect(headerFacility(null, ['*'], names)).toBeNull();
  });
});

describe('shell API', () => {
  it('calls the platform endpoints with Idempotency-Key on privacy requests', async () => {
    const calls: { url: string; init: RequestInit }[] = [];
    const c = createApiClient({ baseUrl: 'https://x', getAccessToken: async () => 'AT', refreshAccessToken: async () => null,
      fetchImpl: (async (url: string, init: RequestInit) => {
        calls.push({ url, init });
        const body = url.endsWith('facilities') ? { items: [{ facilityId: 'F1', name: 'N' }] } : url.endsWith('mobile') ? { minVersion: '1.0', latestVersion: '1.0', maintenance: true } : { id: 'r1', type: 'export', status: 'received' };
        return new Response(JSON.stringify(body), { status: 200 });
      }) as unknown as typeof fetch });
    const s = shellApi(c);
    expect((await s.appConfig())?.maintenance).toBe(true);
    expect(await s.facilities()).toEqual([{ facilityId: 'F1', name: 'N' }]);
    await s.requestPrivacy('export', '  hi ', 'key-1');
    await s.accept('2026-11-01', '1.0.0');
    const pr = calls.find((x) => x.url.endsWith(shellPaths.privacyRequests))!;
    expect((pr.init.headers as Record<string, string>)['Idempotency-Key']).toBe('key-1');
    expect(JSON.parse(pr.init.body as string)).toEqual({ type: 'export', note: 'hi' });
    expect(JSON.parse(calls.find((x) => x.url.endsWith(shellPaths.policy))!.init.body as string)).toEqual({ version: '2026-11-01', appVersion: '1.0.0' });
  });
});

describe('help and support', () => {
  it('scrubs tokens, e-mails and numbers and adds diagnostics', () => {
    expect(scrub('call +237 6 99 00 11 22 or a@b.cm token eyJabcdefghijkl.eyJabcdefghijkl.sig')).toBe('call [number] or [email] token [token]');
    const r = problemReport('Crash on sync screen', { appVersion: '1.2.0', build: '42', platform: 'android', osVersion: '14', device: 'Pixel', locale: 'fr' }, 'subj');
    expect(r.body).toContain('App: 1.2.0 (42)');
    expect(r.mailto).toMatch(/^mailto:[^?]+\?subject=subj&body=/);
  });
  it('lists the licence of every shipped dependency', () => {
    const pkg = require('../package.json') as { dependencies: Record<string, string> };
    expect(LICENCES.map((l) => l.name).sort()).toEqual(Object.keys(pkg.dependencies).sort());
    for (const l of LICENCES) {
      const file = path.join(__dirname, '..', 'node_modules', l.name, 'package.json');
      expect((JSON.parse(fs.readFileSync(file, 'utf8')) as { license: string }).license).toBe(l.licence);
    }
  });
});

describe('session end reason (session-expired screen)', () => {
  function mk(refresh: () => Promise<TokenSet>) {
    const m = new Map<string, string>();
    const store: SecureStoreLike = { getItemAsync: async (k) => m.get(k) ?? null, setItemAsync: async (k, v) => { m.set(k, v); }, deleteItemAsync: async (k) => { m.delete(k); } };
    return createSession({ store, biometric: { available: async () => false, authenticate: async () => false }, tokens: { refresh, revoke: async () => undefined }, now: () => 1000 });
  }
  const tok: TokenSet = { accessToken: jwt({ sub: 'u1', realm_access: { roles: ['clinician'] } }), refreshToken: 'rt', idToken: null, expiresAt: 0 };
  it('marks a rejected refresh as expired, inactivity as inactive, and clears on sign-in / sign-out', async () => {
    const s = mk(async () => { throw new Error('invalid_grant'); });
    await s.completeLogin(tok);
    expect(s.getEndReason()).toBeNull();
    await s.refresh();
    expect(s.getStatus()).toBe('signedOut');
    expect(s.getEndReason()).toBe('expired');
    await s.completeLogin(tok);
    expect(s.getEndReason()).toBeNull();
    s.lock();
    expect(s.getEndReason()).toBe('inactive');
    s.clearEndReason();
    expect(s.getEndReason()).toBeNull();
    await s.completeLogin(tok);
    await s.logout();
    expect(s.getEndReason()).toBeNull();
  });
});
