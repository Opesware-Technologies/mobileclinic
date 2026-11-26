/**
 * No session / expired session / refused sign-in: a 401 must end the session ("Your session expired — sign in again"),
 * never hide a module or read as "not switched on for your clinic". Sign-in errors are explained, not swallowed.
 */
import { createApiClient } from '../src/api/client';
import { ApiProblem, toProblemInfo } from '../src/api/problem';
import { applyApiFlags, featureOn, isFeatureOff, noteFeatureOff, resetCapabilities } from '../src/api/capabilities';
import { createSession, type SecureStoreLike, type TokenSet } from '../src/auth/session';
import { BrokerError } from '../src/auth/native/api';
import { errorFor, loginReducer, initialLoginState } from '../src/auth/native/loginMachine';
import { isServerSideCode, oauthCodeOf, oauthErrorText } from '../src/auth/oauthErrors';
import { jwt } from '../test-utils/helpers';

const json = (status: number, body: unknown) => ({
  ok: status >= 200 && status < 300, status, headers: { get: () => null }, text: async () => JSON.stringify(body),
}) as unknown as Response;

beforeEach(() => resetCapabilities());

describe('API client: 401 is a session problem, never a module problem', () => {
  function client(o: { token: string | null; refreshed: string | null; answers: Response[] }) {
    const onSessionRejected = jest.fn(); const onProblem = jest.fn((_m: string, p: string, e: ApiProblem) => noteFeatureOff(p, e));
    const answers = [...o.answers];
    const c = createApiClient({
      baseUrl: 'https://x', getAccessToken: async () => o.token, refreshAccessToken: jest.fn(async () => o.refreshed),
      fetchImpl: (async () => answers.shift()!) as unknown as typeof fetch, onSessionRejected, onProblem,
    });
    return { c, onSessionRejected, onProblem };
  }
  it('no session: 401 on api-flags after a failed refresh -> session rejected, nothing hidden', async () => {
    const { c, onSessionRejected } = client({ token: null, refreshed: null, answers: [json(401, { status: 401 })] });
    await expect(c.get('/api/v1/platform/api-flags')).rejects.toBeInstanceOf(ApiProblem);
    expect(onSessionRejected).toHaveBeenCalledTimes(1);
    expect(featureOn('shifts')).toBe(true);
    expect(featureOn('messaging')).toBe(true);
  });
  it('refreshed token rejected too -> session rejected', async () => {
    const { c, onSessionRejected } = client({ token: 'old', refreshed: 'new', answers: [json(401, {}), json(401, {})] });
    await expect(c.get('/api/v1/workforce/my-shifts')).rejects.toBeInstanceOf(ApiProblem);
    expect(onSessionRejected).toHaveBeenCalledTimes(1);
    expect(featureOn('shifts')).toBe(true);
  });
  it('a refresh that fixes the 401 is invisible', async () => {
    const { c, onSessionRejected } = client({ token: 'old', refreshed: 'new', answers: [json(401, {}), json(200, { ok: 1 })] });
    await expect(c.get('/api/v1/workforce/my-shifts')).resolves.toEqual({ ok: 1 });
    expect(onSessionRejected).not.toHaveBeenCalled();
  });
  it('only an authenticated module-gate 404 hides a module', async () => {
    const { c, onSessionRejected } = client({ token: 't', refreshed: null, answers: [json(404, { type: 'https://opeshealth.example/problems/not-found', title: 'NOT_FOUND', status: 404, detail: 'module API not enabled for this tenant' })] });
    await expect(c.get('/api/v1/workforce/my-shifts')).rejects.toBeInstanceOf(ApiProblem);
    expect(onSessionRejected).not.toHaveBeenCalled();
    expect(featureOn('shifts')).toBe(false);
  });
  it('401 / 403 / 5xx are never "not switched on"', () => {
    for (const s of [401, 403, 500, 502, 503]) expect(isFeatureOff(new ApiProblem(s, { status: s, detail: 'module API not enabled for this tenant' }))).toBe(false);
    for (const s of [401, 403, 500]) noteFeatureOff('/api/v1/workforce/my-shifts', new ApiProblem(s, { status: s, detail: 'module API not enabled for this tenant' }));
    expect(featureOn('shifts')).toBe(true);
    expect(toProblemInfo(new ApiProblem(401, { status: 401 })).kind).toBe('unauthorized');
  });
  it('api-flags failure keeps the previous switches (never "all off")', () => {
    applyApiFlags({ flags: { workforce: true, secure_comms: false } });
    expect(applyApiFlags(undefined)).toBe(false);          // 401 / 5xx / network: nothing applied
    expect(applyApiFlags({ status: 401, title: 'Unauthorized' })).toBe(false);
    expect(featureOn('shifts')).toBe(true);
    expect(featureOn('messaging')).toBe(false);
  });
});

describe('session.expire()', () => {
  function store(): SecureStoreLike {
    const m = new Map<string, string>();
    return { getItemAsync: async (k) => m.get(k) ?? null, setItemAsync: async (k, v) => { m.set(k, v); }, deleteItemAsync: async (k) => { m.delete(k); }, canUseBiometricAuthentication: () => false };
  }
  const tok = (): TokenSet => ({ accessToken: jwt({ sub: 'u1', realm_access: { roles: ['clinician'] } }), refreshToken: 'rt', idToken: null, expiresAt: 10_000_000 });
  it('ends a signed-in session with reason "expired" (the gate then shows the session-expired screen)', async () => {
    const s = createSession({ store: store(), biometric: { available: async () => true, authenticate: async () => true }, tokens: { refresh: async () => tok(), revoke: async () => undefined }, now: () => 1 });
    await s.init(); await s.completeLogin(tok());
    expect(s.getStatus()).toBe('signedIn');
    await s.expire();
    expect(s.getStatus()).toBe('signedOut');
    expect(s.getEndReason()).toBe('expired');
    expect(s.getUser()).toBeNull();
    expect(await s.getAccessToken()).toBeNull();
    await s.expire(); // idempotent
    expect(s.getStatus()).toBe('signedOut');
  });
});

describe('sign-in errors are explained, not swallowed', () => {
  it('invalid_scope (browser redirect ?error=invalid_scope) -> plain words + code, EN and FR', () => {
    expect(oauthCodeOf({ type: 'error', params: { error: 'invalid_scope', error_description: 'Invalid scopes: openid profile' } })).toBe('invalid_scope');
    expect(oauthErrorText('invalid_scope', 'en')).toMatch(/refused the sign-in settings.*administrator.*Error code: invalid_scope/);
    expect(oauthErrorText('invalid_scope', 'fr')).toMatch(/a refusé les paramètres de connexion.*Code d’erreur : invalid_scope/);
  });
  it('token exchange TokenError carries its code', () => {
    expect(oauthCodeOf(Object.assign(new Error('x'), { code: 'unauthorized_client' }))).toBe('unauthorized_client');
    expect(oauthCodeOf(new Error('boom'))).toBe('unknown');
    expect(oauthErrorText('unknown', 'en')).toMatch(/Sign-in failed.*Error code: unknown/);
  });
  it('code text is sanitised', () => { expect(oauthErrorText('<b>x</b>', 'en')).toMatch(/Error code: bxb$/); });
  it('native broker: Keycloak invalid_scope passed through -> "server" error with the code, not "check your details"', () => {
    const f = errorFor(new BrokerError('unknown', 400, null, 'invalid_scope'), 0);
    expect(f).toEqual({ error: 'server', retryAt: null, code: 'invalid_scope' });
    const st = loginReducer(initialLoginState, { type: 'fail', error: f.error, code: f.code });
    expect(st.errorCode).toBe('invalid_scope');
    // wrong password stays deliberately generic (no account enumeration)
    expect(errorFor(new BrokerError('invalid_credentials', 401, null, 'invalid_credentials'), 0).error).toBe('generic');
    expect(isServerSideCode('invalid_credentials')).toBe(false);
  });
});
