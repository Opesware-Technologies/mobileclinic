/**
 * Native sign-in state machine (framework-free, unit-tested). Paths:
 *   credentials --password--> code ------------------------------> token -> done
 *                          \-> otp (6 digits) -> code -> token -> done
 *                          \-> otpEnroll (QR / secret, then first code) -> code -> token -> done
 *   credentials --passkey (discoverable, no identifier)--> code -> token -> done
 * Every path is PKCE-bound: the verifier never leaves the device; /token releases tokens only to it.
 * Errors are deliberately generic (no account enumeration); rate limits / lockouts carry a retry time.
 */
import { BrokerError, type NativeAuthApi, type OtpEnrollment } from './api';
import type { Pkce, PkceFactory } from './pkce';
import type { TokenSet } from '../session';
import { isServerSideCode } from '../oauthErrors';

export type LoginStep = 'credentials' | 'otp' | 'otpEnroll' | 'done';
export type LoginBusy = null | 'password' | 'passkey' | 'otp';
export type LoginError = 'unavailable' | 'generic' | 'rateLimited' | 'locked' | 'otpInvalid' | 'expired' | 'network' | 'passkeyUnavailable' | 'server';

export interface LoginState {
  step: LoginStep;
  busy: LoginBusy;
  flowId: string | null;
  enrollment: OtpEnrollment | null;
  error: LoginError | null;
  /** with error 'server': the OAuth / broker code (e.g. invalid_scope), explained in plain words by oauthErrorText */
  errorCode?: string | null;
  /** epoch ms when a rate limit / lockout ends (null = unknown or none) */
  retryAt: number | null;
}

export const initialLoginState: LoginState = { step: 'credentials', busy: null, flowId: null, enrollment: null, error: null, retryAt: null };

export type LoginEvent =
  | { type: 'begin'; busy: Exclude<LoginBusy, null> }
  | { type: 'needOtp'; flowId: string }
  | { type: 'needEnroll'; flowId: string; enrollment: OtpEnrollment }
  | { type: 'done' }
  | { type: 'fail'; error: LoginError; retryAt?: number | null; code?: string | null }
  | { type: 'cancelled' }
  | { type: 'back' }
  | { type: 'clearError' };

export function loginReducer(s: LoginState, e: LoginEvent): LoginState {
  switch (e.type) {
    case 'begin': return { ...s, busy: e.busy, error: null };
    case 'needOtp': return { ...s, busy: null, step: 'otp', flowId: e.flowId, enrollment: null, error: null };
    case 'needEnroll': return { ...s, busy: null, step: 'otpEnroll', flowId: e.flowId, enrollment: e.enrollment, error: null };
    case 'done': return { ...s, busy: null, step: 'done', flowId: null, enrollment: null, error: null, retryAt: null };
    case 'cancelled': return { ...s, busy: null };
    case 'fail':
      // an expired / used flow sends the user back to the first step; everything else stays where it is
      if (e.error === 'expired') return { ...initialLoginState, error: 'expired' };
      return { ...s, busy: null, error: e.error, retryAt: e.retryAt ?? null, errorCode: e.code ?? null };
    case 'back': return { ...initialLoginState };
    case 'clearError': return { ...s, error: null };
    default: return s;
  }
}

/** Broker error -> what the user is told. Unknown account, wrong password and disabled account all read the same. */
export function errorFor(e: unknown, now: number): { error: LoginError; retryAt: number | null; code?: string | null } {
  if (!(e instanceof BrokerError)) return { error: 'generic', retryAt: null };
  // server / app-registration problem passed through from Keycloak (invalid_scope, unauthorized_client, ...): say so, never "check your details"
  if (isServerSideCode(e.raw)) return { error: 'server', retryAt: null, code: e.raw };
  // phone offline / server unreachable (fetch threw): "no internet connection", not the "being switched on" message
  if (e.code === 'network') return { error: 'network', retryAt: null };
  // broker not deployed / switched off on this server (404, 501, 502, 503): friendly "not yet" message, never a raw error
  if ((e.code === 'unknown' && [404, 501, 502, 503].includes(e.status))) return { error: 'unavailable', retryAt: null };
  const retryAt = e.retryAfterSec ? now + e.retryAfterSec * 1000 : null;
  switch (e.code) {
    case 'rate_limited': return { error: 'rateLimited', retryAt };
    case 'locked': return { error: 'locked', retryAt };
    case 'invalid_otp': return { error: 'otpInvalid', retryAt: null };
    case 'flow_invalid':
    case 'invalid_grant': return { error: 'expired', retryAt: null };
    default: return { error: 'generic', retryAt: null };
  }
}

export interface PasskeyLike {
  isSupported(): boolean;
  /** Platform assertion for the given WebAuthn request options; null when the user cancelled. */
  get(publicKey: Record<string, unknown>): Promise<unknown | null>;
}

export interface LoginDeps {
  api: NativeAuthApi;
  pkce: PkceFactory;
  passkey: PasskeyLike;
  /** Hand the tokens to the session (src/auth/session.ts completeLogin). */
  complete: (t: TokenSet) => Promise<void>;
  now?: () => number;
}

export const OTP_LENGTH = 6;
export const isOtpCode = (c: string) => new RegExp(`^\\d{${OTP_LENGTH}}$`).test(c);
/** Digits only, at most 6: what the OTP boxes keep from typing, paste or the SMS/one-time-code autofill. */
export const sanitizeOtp = (raw: string) => raw.replace(/\D/g, '').slice(0, OTP_LENGTH);

export function createLoginController(deps: LoginDeps) {
  const now = deps.now ?? Date.now;
  let state = initialLoginState;
  let pkce: Pkce | null = null;
  const listeners = new Set<() => void>();
  const dispatch = (e: LoginEvent) => { state = loginReducer(state, e); listeners.forEach((l) => l()); };
  const fail = (e: unknown) => { const f = errorFor(e, now()); dispatch({ type: 'fail', error: f.error, retryAt: f.retryAt, code: f.code ?? null }); };
  const blocked = () => state.busy !== null || (state.retryAt !== null && now() < state.retryAt);

  async function finish(code: string) {
    if (!pkce) throw new BrokerError('flow_invalid', 400);
    const tokens = await deps.api.token(code, pkce.verifier);
    pkce = null;
    await deps.complete(tokens);
    dispatch({ type: 'done' });
  }

  return {
    getState: () => state,
    subscribe(fn: () => void) { listeners.add(fn); return () => { listeners.delete(fn); }; },

    /** identifier (already normalised) + password; tenant = optional clinic code for staff IDs. */
    async signIn(identifier: string, password: string, tenant?: string) {
      if (blocked() || !identifier || !password) return;
      dispatch({ type: 'begin', busy: 'password' });
      try {
        pkce = await deps.pkce();
        const { flowId } = await deps.api.start(identifier, pkce.challenge, tenant?.trim() || undefined);
        const r = await deps.api.password(flowId, password);
        if (r.next === 'code') await finish(r.code);
        else if (r.next === 'otp') dispatch({ type: 'needOtp', flowId: r.flowId });
        else dispatch({ type: 'needEnroll', flowId: r.flowId, enrollment: r.enrollment });
      } catch (e) { fail(e); }
    },

    async submitOtp(raw: string) {
      const code = sanitizeOtp(raw);
      if (state.busy !== null || !state.flowId || !isOtpCode(code)) return;
      dispatch({ type: 'begin', busy: 'otp' });
      try {
        const r = await deps.api.otp(state.flowId, code);
        await finish(r.code);
      } catch (e) { fail(e); }
    },

    async signInWithPasskey() {
      if (blocked()) return;
      if (!deps.passkey.isSupported()) { dispatch({ type: 'fail', error: 'passkeyUnavailable' }); return; }
      dispatch({ type: 'begin', busy: 'passkey' });
      try {
        pkce = await deps.pkce();
        const opts = await deps.api.passkeyOptions(pkce.challenge);
        const credential = await deps.passkey.get(opts.publicKey);
        if (!credential) { pkce = null; dispatch({ type: 'cancelled' }); return; }
        const r = await deps.api.passkeyVerify(opts.flowId, credential);
        await finish(r.code);
      } catch (e) {
        // the platform throws on user cancel on some OS versions: treat a non-broker error from the sheet as a cancel, not a failure
        if (!(e instanceof BrokerError)) { pkce = null; dispatch({ type: 'cancelled' }); return; }
        fail(e);
      }
    },

    back() { pkce = null; dispatch({ type: 'back' }); },
    clearError() { dispatch({ type: 'clearError' }); },
  };
}
export type LoginController = ReturnType<typeof createLoginController>;
