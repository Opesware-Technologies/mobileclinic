import { BrokerError, createNativeAuthApi, type NativeAuthApi } from '../api';
import { createLoginController, errorFor, initialLoginState, isOtpCode, loginReducer, sanitizeOtp, type PasskeyLike } from '../loginMachine';
import { issuerOf, routingTokenEndpoint } from '../routing';
import { len, lfr } from '../strings';
import type { TokenSet } from '../../session';

const TOKENS: TokenSet = { accessToken: 'at', refreshToken: 'rt', idToken: null, expiresAt: 1 };
const enrollment = { secret: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/Medicabria:demo?secret=JBSWY3DPEHPK3PXP', digits: 6, period: 30, algorithm: 'SHA1' };

function setup(over: Partial<NativeAuthApi> = {}, passkey: Partial<PasskeyLike> = {}) {
  const calls: string[] = [];
  const api: NativeAuthApi = {
    start: jest.fn(async (id: string, ch: string) => { calls.push(`start:${id}:${ch}`); return { flowId: 'f1', methods: ['password', 'passkey'] }; }),
    password: jest.fn(async () => ({ next: 'code' as const, code: 'c1' })),
    otp: jest.fn(async () => ({ code: 'c2' })),
    passkeyOptions: jest.fn(async (ch: string) => { calls.push(`pkopts:${ch}`); return { flowId: 'pf', publicKey: { challenge: 'abc', rpId: 'medicabria.com' } }; }),
    passkeyVerify: jest.fn(async () => ({ code: 'c3' })),
    token: jest.fn(async (code: string, verifier: string) => { calls.push(`token:${code}:${verifier}`); return TOKENS; }),
    ...over,
  };
  const pk: PasskeyLike = { isSupported: () => true, get: jest.fn(async () => ({ id: 'cred', rawId: 'cred', type: 'public-key', response: {} })), ...passkey };
  const complete = jest.fn(async () => undefined);
  let n = 0;
  const now = { t: 1_000_000 };
  const ctl = createLoginController({ api, passkey: pk, complete, pkce: async () => { n++; return { verifier: `v${n}`, challenge: `c${n}` }; }, now: () => now.t });
  return { ctl, api, pk, complete, calls, now };
}

describe('password path', () => {
  it('password without 2FA -> token exchange with the SAME PKCE verifier -> session', async () => {
    const { ctl, complete, calls } = setup();
    await ctl.signIn('+237699123456', 'pw');
    expect(calls).toEqual(['start:+237699123456:c1', 'token:c1:v1']);
    expect(complete).toHaveBeenCalledWith(TOKENS);
    expect(ctl.getState().step).toBe('done');
  });

  it('wrong details read as one generic error (no enumeration) and stay on the form', async () => {
    const { ctl, complete } = setup({ password: jest.fn(async () => { throw new BrokerError('invalid_credentials', 401); }) });
    await ctl.signIn('nobody@x.cm', 'pw');
    expect(ctl.getState()).toMatchObject({ step: 'credentials', error: 'generic', busy: null });
    expect(complete).not.toHaveBeenCalled();
  });

  it('rate limit carries Retry-After and blocks submits until it passes', async () => {
    const pw = jest.fn(async () => { throw new BrokerError('rate_limited', 429, 90); });
    const { ctl, now } = setup({ password: pw });
    await ctl.signIn('MB-1', 'pw');
    expect(ctl.getState()).toMatchObject({ error: 'rateLimited', retryAt: now.t + 90_000 });
    await ctl.signIn('MB-1', 'pw');
    expect(pw).toHaveBeenCalledTimes(1);
    now.t += 90_000;
    await ctl.signIn('MB-1', 'pw');
    expect(pw).toHaveBeenCalledTimes(2);
  });

  it('locked account', async () => {
    const { ctl } = setup({ start: jest.fn(async () => { throw new BrokerError('locked', 429, 600); }) });
    await ctl.signIn('MB-1', 'pw');
    expect(ctl.getState().error).toBe('locked');
  });

  it('ignores empty input and double submits', async () => {
    const { ctl, api } = setup();
    await ctl.signIn('', 'pw');
    await ctl.signIn('MB-1', '');
    expect(api.start).not.toHaveBeenCalled();
    await Promise.all([ctl.signIn('MB-1', 'pw'), ctl.signIn('MB-1', 'pw')]);
    expect(api.start).toHaveBeenCalledTimes(1);
  });
});

describe('OTP branch', () => {
  it('asks for the 6-digit code, then exchanges', async () => {
    const { ctl, api, complete, calls } = setup({ password: jest.fn(async () => ({ next: 'otp' as const, flowId: 'f2' })) });
    await ctl.signIn('MB-1', 'pw');
    expect(ctl.getState()).toMatchObject({ step: 'otp', flowId: 'f2' });
    await ctl.submitOtp('12345'); // too short: nothing sent
    expect(api.otp).not.toHaveBeenCalled();
    await ctl.submitOtp('123 456'); // pasted with a space
    expect(api.otp).toHaveBeenCalledWith('f2', '123456');
    expect(calls).toContain('token:c2:v1');
    expect(complete).toHaveBeenCalled();
    expect(ctl.getState().step).toBe('done');
  });

  it('a wrong code keeps the OTP step usable', async () => {
    const otp = jest.fn(async () => { throw new BrokerError('invalid_otp', 401); });
    const { ctl } = setup({ password: jest.fn(async () => ({ next: 'otp' as const, flowId: 'f2' })), otp });
    await ctl.signIn('MB-1', 'pw');
    await ctl.submitOtp('000000');
    expect(ctl.getState()).toMatchObject({ step: 'otp', error: 'otpInvalid', flowId: 'f2' });
  });

  it('an expired flow goes back to the first step', async () => {
    const { ctl } = setup({ password: jest.fn(async () => ({ next: 'otp' as const, flowId: 'f2' })), otp: jest.fn(async () => { throw new BrokerError('flow_invalid', 400); }) });
    await ctl.signIn('MB-1', 'pw');
    await ctl.submitOtp('123456');
    expect(ctl.getState()).toMatchObject({ step: 'credentials', error: 'expired', flowId: null });
  });

  it('first-time enrolment shows the secret, then accepts the first code', async () => {
    const { ctl, api } = setup({ password: jest.fn(async () => ({ next: 'otp_enroll' as const, flowId: 'f3', enrollment })) });
    await ctl.signIn('MB-1', 'pw');
    expect(ctl.getState()).toMatchObject({ step: 'otpEnroll', enrollment });
    await ctl.submitOtp('654321');
    expect(api.otp).toHaveBeenCalledWith('f3', '654321');
    expect(ctl.getState().step).toBe('done');
  });

  it('back resets to the form', async () => {
    const { ctl } = setup({ password: jest.fn(async () => ({ next: 'otp' as const, flowId: 'f2' })) });
    await ctl.signIn('MB-1', 'pw');
    ctl.back();
    expect(ctl.getState()).toEqual(initialLoginState);
  });

  it('sanitises typing, paste and autofill', () => {
    expect(sanitizeOtp('12-34 56789')).toBe('123456');
    expect(isOtpCode('123456')).toBe(true);
    expect(isOtpCode('12345a')).toBe(false);
  });
});

describe('passkey branch', () => {
  it('options -> platform assertion -> verify -> token, no identifier', async () => {
    const { ctl, api, pk, calls, complete } = setup();
    await ctl.signInWithPasskey();
    expect(calls[0]).toBe('pkopts:c1');
    expect(pk.get).toHaveBeenCalledWith({ challenge: 'abc', rpId: 'medicabria.com' });
    expect(api.passkeyVerify).toHaveBeenCalledWith('pf', expect.objectContaining({ id: 'cred' }));
    expect(calls).toContain('token:c3:v1');
    expect(complete).toHaveBeenCalled();
  });
  it('user cancel is silent', async () => {
    const { ctl, api } = setup({}, { get: jest.fn(async () => null) });
    await ctl.signInWithPasskey();
    expect(ctl.getState()).toMatchObject({ step: 'credentials', error: null, busy: null });
    expect(api.passkeyVerify).not.toHaveBeenCalled();
  });
  it('a platform exception counts as a cancel', async () => {
    const { ctl } = setup({}, { get: jest.fn(async () => { throw new Error('UserCancelled'); }) });
    await ctl.signInWithPasskey();
    expect(ctl.getState().error).toBeNull();
  });
  it('unsupported device says so', async () => {
    const { ctl, api } = setup({}, { isSupported: () => false });
    await ctl.signInWithPasskey();
    expect(ctl.getState().error).toBe('passkeyUnavailable');
    expect(api.passkeyOptions).not.toHaveBeenCalled();
  });
  it('unknown credential is the generic error', async () => {
    const { ctl } = setup({ passkeyVerify: jest.fn(async () => { throw new BrokerError('invalid_credentials', 401); }) });
    await ctl.signInWithPasskey();
    expect(ctl.getState().error).toBe('generic');
  });
});

describe('reducer / error mapping', () => {
  it('maps every broker code', () => {
    const m = (c: ConstructorParameters<typeof BrokerError>[0]) => errorFor(new BrokerError(c, 400), 0).error;
    expect([m('invalid_credentials'), m('invalid_request'), m('unknown'), m('network'), m('invalid_grant'), m('invalid_otp')])
      .toEqual(['generic', 'generic', 'generic', 'network', 'expired', 'otpInvalid']);
    expect(errorFor(new Error('x'), 0).error).toBe('generic');
  });
  it('clearError', () => expect(loginReducer({ ...initialLoginState, error: 'generic' }, { type: 'clearError' }).error).toBeNull());
});

describe('broker not live yet (PR #342) / clinic code (PR #337)', () => {
  const res = (status: number, body: unknown) =>
    ({ ok: status < 400, status, json: async () => body, headers: { get: () => null } }) as unknown as Response;
  it.each([404, 503])('a %i from /start is the friendly "being switched on" error, not a raw one', async (status) => {
    const api = createNativeAuthApi('https://h.test', (async () => res(status, { title: 'Not Found' })) as unknown as typeof fetch);
    const ctl = createLoginController({ api, passkey: { isSupported: () => true, get: async () => null }, complete: async () => undefined, pkce: async () => ({ verifier: 'v', challenge: 'c' }) });
    await ctl.signIn('MB-0042', 'pw');
    expect(ctl.getState()).toMatchObject({ step: 'credentials', error: 'unavailable', busy: null });
  });
  it('a network failure (phone offline) is the "no internet connection" error, not "being switched on"', async () => {
    const api = createNativeAuthApi('https://h.test', (async () => { throw new TypeError('offline'); }) as unknown as typeof fetch);
    const ctl = createLoginController({ api, passkey: { isSupported: () => true, get: async () => null }, complete: async () => undefined, pkce: async () => ({ verifier: 'v', challenge: 'c' }) });
    await ctl.signIn('a@b.cm', 'pw');
    expect(ctl.getState().error).toBe('network');
    expect(len.errNetwork).toBe('No internet connection. Check your connection and try again.');
    expect(lfr.errNetwork).toBe('Pas de connexion Internet. Vérifiez votre connexion et réessayez.');
    expect(len.errUnavailable).toMatch(/being switched on/);
  });
  it('sends the clinic code as tenant in the /start body for staff IDs, and omits it when blank', async () => {
    const f = jest.fn(async () => res(200, { flowId: 'f', methods: ['password'] }));
    const api = createNativeAuthApi('https://h.test', f as unknown as typeof fetch);
    const ctl = createLoginController({ api: { ...api, password: async () => ({ next: 'otp', flowId: 'f' }) }, passkey: { isSupported: () => true, get: async () => null }, complete: async () => undefined, pkce: async () => ({ verifier: 'v', challenge: 'c' }) });
    await ctl.signIn('MB-0042', 'pw', ' DEMO1 ');
    expect(JSON.parse(String((f.mock.calls[0] as unknown as [string, RequestInit])[1].body))).toEqual({ identifier: 'MB-0042', codeChallenge: 'c', codeChallengeMethod: 'S256', tenant: 'DEMO1' });
    ctl.back();
    await ctl.signIn('MB-0042', 'pw', '');
    expect(JSON.parse(String((f.mock.calls[1] as unknown as [string, RequestInit])[1].body))).not.toHaveProperty('tenant');
  });
});

describe('broker HTTP client', () => {
  const res = (status: number, body: unknown, headers: Record<string, string> = {}) =>
    ({ ok: status < 400, status, json: async () => body, headers: { get: (k: string) => headers[k] ?? null } }) as unknown as Response;
  it('posts JSON to /api/v1/auth/native and parses tokens', async () => {
    const f = jest.fn(async () => res(200, { accessToken: 'a', refreshToken: 'r', idToken: null, expiresIn: 60 }));
    const api = createNativeAuthApi('https://h.test/', f as unknown as typeof fetch, () => 1000);
    await expect(api.token('c', 'v')).resolves.toEqual({ accessToken: 'a', refreshToken: 'r', idToken: null, expiresAt: 61_000 });
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe('https://h.test/api/v1/auth/native/token');
    expect(JSON.parse(String(init.body))).toEqual({ code: 'c', codeVerifier: 'v' });
    expect(init.credentials).toBe('omit');
  });
  it('maps problem codes and Retry-After; unknown codes are not trusted', async () => {
    const api = createNativeAuthApi('https://h.test', (async () => res(429, { code: 'rate_limited' }, { 'Retry-After': '30' })) as unknown as typeof fetch);
    await expect(api.start('x', 'c')).rejects.toMatchObject({ code: 'rate_limited', retryAfterSec: 30 });
    const api2 = createNativeAuthApi('https://h.test', (async () => res(401, { code: 'user_not_found' })) as unknown as typeof fetch);
    await expect(api2.password('f', 'p')).rejects.toMatchObject({ code: 'unknown' });
    const api3 = createNativeAuthApi('https://h.test', (async () => { throw new TypeError('offline'); }) as unknown as typeof fetch);
    await expect(api3.start('x', 'c')).rejects.toMatchObject({ code: 'network' });
  });
});

describe('token routing', () => {
  const jwt = (claims: object) => `h.${Buffer.from(JSON.stringify(claims)).toString('base64url')}.s`;
  it('sends Keycloak-issued refresh tokens back to Keycloak and everything else to the broker', async () => {
    expect(issuerOf(jwt({ azp: 'medicabria-mobile' }), 'medicabria-mobile')).toBe('keycloak');
    expect(issuerOf(jwt({ azp: 'medicabria-native-broker' }), 'medicabria-mobile')).toBe('broker');
    expect(issuerOf('opaque', 'medicabria-mobile')).toBe('broker');
    const broker = { refresh: jest.fn(async () => TOKENS), revoke: jest.fn(async () => undefined) };
    const kc = { refresh: jest.fn(async () => TOKENS), revoke: jest.fn(async () => undefined) };
    const ep = routingTokenEndpoint(broker, kc, 'medicabria-mobile');
    await ep.refresh(jwt({ azp: 'medicabria-mobile' }));
    await ep.revoke('opaque');
    expect(kc.refresh).toHaveBeenCalledTimes(1);
    expect(broker.revoke).toHaveBeenCalledTimes(1);
  });
});
