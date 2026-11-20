import { createSession, K_PREFS, K_REFRESH, userFromAccessToken, type SecureStoreLike, type TokenSet } from '../src/auth/session';
import { jwt } from '../test-utils/helpers';

function store(canBio = true) {
  const m = new Map<string, string>();
  const opts: Record<string, unknown> = {};
  const s: SecureStoreLike & { m: Map<string, string>; opts: Record<string, unknown> } = {
    m, opts,
    getItemAsync: async (k) => m.get(k) ?? null,
    setItemAsync: async (k, v, o) => { m.set(k, v); opts[k] = o; },
    deleteItemAsync: async (k) => { m.delete(k); },
    canUseBiometricAuthentication: () => canBio,
  };
  return s;
}
const tok = (n = 1, now = 0): TokenSet => ({
  accessToken: jwt({ sub: 'u1', name: 'Nurse One', preferred_username: 'n1', realm_access: { roles: ['triage_nurse', 'offline_access'] }, tenant_id: 't1', allowed_facility_ids: ['F1'], amr: ['pwd', 'otp'], n }),
  refreshToken: `rt${n}`, idToken: null, expiresAt: now + 300_000,
});

function setup(o: { canBio?: boolean; bioOk?: boolean; refresh?: () => Promise<TokenSet> } = {}) {
  const s = store(o.canBio ?? true);
  let now = 1_000;
  const revoked: string[] = [];
  const refresh = jest.fn(o.refresh ?? (async () => tok(2, now)));
  const session = createSession({
    store: s,
    biometric: { available: async () => true, authenticate: jest.fn(async () => o.bioOk ?? true) },
    tokens: { refresh, revoke: async (t) => { revoked.push(t); } },
    now: () => now,
  });
  return { s, session, refresh, revoked, tick: (ms: number) => { now += ms; } };
}

describe('session / token storage', () => {
  it('reads display claims and roles from the access token', () => {
    const u = userFromAccessToken(tok().accessToken);
    expect(u).toMatchObject({ subject: 'u1', roles: ['triage_nurse'], tenantId: 't1', facilityIds: ['F1'], mfaVerified: true });
  });

  it('keeps tokens in memory only while biometrics are off', async () => {
    const { s, session } = setup();
    await session.init();
    expect(session.getStatus()).toBe('signedOut');
    await session.completeLogin(tok());
    expect(session.getStatus()).toBe('signedIn');
    expect(s.m.has(K_REFRESH)).toBe(false);
    expect([...s.m.values()].join()).not.toContain('h.');
  });

  it('enabling biometrics stores the refresh token behind requireAuthentication', async () => {
    const { s, session } = setup();
    await session.init();
    await session.completeLogin(tok());
    expect(await session.setBiometric(true)).toBe(true);
    expect(s.m.get(K_REFRESH)).toBe('rt1');
    expect(s.opts[K_REFRESH]).toMatchObject({ requireAuthentication: true });
  });

  it('lock drops the access token; biometric unlock refreshes with the server', async () => {
    const { session, refresh } = setup();
    await session.init();
    await session.completeLogin(tok());
    await session.setBiometric(true);
    session.lock();
    expect(session.getStatus()).toBe('locked');
    expect(await session.getAccessToken()).toBeNull();
    expect(await session.unlock()).toBe('ok');
    expect(refresh).toHaveBeenCalledWith('rt1');
    expect(session.getStatus()).toBe('signedIn');
  });

  it('a cold start with biometrics enabled starts locked', async () => {
    const { s, session } = setup();
    s.m.set(K_PREFS, JSON.stringify({ biometricEnabled: true }));
    await session.init();
    expect(session.getStatus()).toBe('locked');
  });

  it('lock without biometrics signs out (full re-login)', async () => {
    const { session } = setup();
    await session.init();
    await session.completeLogin(tok());
    session.lock();
    expect(session.getStatus()).toBe('signedOut');
  });

  it('where the store cannot bind to biometrics, unlock requires an explicit prompt', async () => {
    const { session } = setup({ canBio: false, bioOk: false });
    await session.init();
    await session.completeLogin(tok());
    await session.setBiometric(true).catch(() => undefined);
    session.lock();
    expect(await session.unlock()).toBe('cancelled');
  });

  it('refreshes once (single flight) when the token is about to expire', async () => {
    const { session, refresh, tick } = setup();
    await session.init();
    await session.completeLogin(tok());
    tick(290_000);
    const [a, b] = await Promise.all([session.getAccessToken(), session.getAccessToken()]);
    expect(a).toBe(b);
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it('a rejected refresh ends the session and wipes the stored token', async () => {
    const { s, session } = setup({ refresh: async () => { throw new Error('invalid_grant'); } });
    await session.init();
    await session.completeLogin(tok());
    await session.setBiometric(true);
    expect(await session.refresh()).toBeNull();
    expect(session.getStatus()).toBe('signedOut');
    expect(s.m.has(K_REFRESH)).toBe(false);
  });

  it('logout revokes the refresh token and clears local secrets', async () => {
    const { s, session, revoked } = setup();
    await session.init();
    await session.completeLogin(tok());
    await session.setBiometric(true);
    await session.logout();
    expect(revoked).toEqual(['rt1']);
    expect(s.m.has(K_REFRESH)).toBe(false);
    expect(session.getPrefs().biometricEnabled).toBe(false);
    expect(session.getStatus()).toBe('signedOut');
  });
});
