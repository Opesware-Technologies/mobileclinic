/**
 * Session manager (framework-free so it is unit-tested): holds tokens, refreshes them (single flight), locks/unlocks
 * with biometrics, and signs out with token revocation.
 *
 * Storage rules:
 *  - Access and ID tokens live in MEMORY only.
 *  - The refresh token is written to expo-secure-store ONLY when the user enabled biometric unlock, and then with
 *    requireAuthentication (iOS Keychain access control / Android Keystore user-auth-bound key) where the device
 *    supports it, so reading it needs a fresh fingerprint/Face ID (or passcode). Without biometrics, nothing survives a
 *    lock or app restart: the user signs in again through Keycloak (password + MFA).
 *  - Biometrics only release the locally stored refresh token; the server still validates every refresh and request.
 */
import { decodeJwtPayload } from '../lib/jwt';
import { rolesFromClaims, type AppRole } from './roles';

export interface SecureStoreLike {
  getItemAsync(key: string, options?: { requireAuthentication?: boolean; authenticationPrompt?: string }): Promise<string | null>;
  setItemAsync(key: string, value: string, options?: { requireAuthentication?: boolean; authenticationPrompt?: string; keychainAccessible?: number }): Promise<void>;
  deleteItemAsync(key: string, options?: { requireAuthentication?: boolean }): Promise<void>;
  canUseBiometricAuthentication?(): boolean;
}

export interface BiometricLike {
  /** True when hardware exists and a biometric is enrolled. */
  available(): Promise<boolean>;
  /** Prompts; device passcode fallback allowed. */
  authenticate(prompt: string): Promise<boolean>;
}

export interface TokenSet { accessToken: string; refreshToken: string | null; idToken: string | null; expiresAt: number }

export interface TokenEndpoint {
  refresh(refreshToken: string): Promise<TokenSet>;
  revoke(token: string): Promise<void>;
}

export interface SessionUser {
  subject: string;
  name: string;
  username: string;
  roles: AppRole[];
  tenantId: string | null;
  facilityIds: string[];
  mfaVerified: boolean;
}

export type SessionStatus = 'loading' | 'signedOut' | 'locked' | 'signedIn';

export interface Prefs { biometricEnabled: boolean; autoLockMinutes: number; language: 'en' | 'fr' | null; lastUserName: string | null; lastSubject: string | null;
  /** in-app Text size (x OS scale, capped 2.0) and high contrast (null = follow the OS) */
  textSize?: 'small' | 'default' | 'large' | 'xl'; highContrast?: boolean | null }

export const K_REFRESH = 'mb.refresh';
export const K_PREFS = 'mb.prefs';
const DEFAULT_PREFS: Prefs = { biometricEnabled: false, autoLockMinutes: 5, language: null, lastUserName: null, lastSubject: null };

export function userFromAccessToken(accessToken: string): SessionUser {
  const c = decodeJwtPayload(accessToken);
  const str = (k: string) => (typeof c[k] === 'string' ? (c[k] as string) : '');
  const amr = Array.isArray(c.amr) ? (c.amr as unknown[]) : [];
  const fac = Array.isArray(c.allowed_facility_ids) ? (c.allowed_facility_ids as unknown[]).filter((x): x is string => typeof x === 'string') : [];
  return {
    subject: str('sub'),
    name: str('name') || str('preferred_username'),
    username: str('preferred_username'),
    roles: rolesFromClaims(c),
    tenantId: str('tenant_id') || null,
    facilityIds: fac,
    mfaVerified: amr.includes('otp') || amr.includes('mfa'),
  };
}

export interface SessionDeps {
  store: SecureStoreLike;
  biometric: BiometricLike;
  tokens: TokenEndpoint;
  now?: () => number;
  /** Refresh this long before expiry. */
  skewMs?: number;
  prompts?: { unlock: string };
}

export function createSession(deps: SessionDeps) {
  const now = deps.now ?? Date.now;
  const skew = deps.skewMs ?? 30_000;
  let status: SessionStatus = 'loading';
  let tokens: TokenSet | null = null;
  let user: SessionUser | null = null;
  let prefs: Prefs = { ...DEFAULT_PREFS };
  let inflight: Promise<string | null> | null = null;
  /** Why the last session ended without an explicit sign-out (drives the session-expired screen); null after sign-in or sign-out. */
  let endReason: 'expired' | 'inactive' | null = null;
  const listeners = new Set<() => void>();
  const emit = () => listeners.forEach((l) => l());
  const set = (s: SessionStatus) => { status = s; emit(); };

  const secureAuthOpts = () => ({
    requireAuthentication: deps.store.canUseBiometricAuthentication?.() ?? false,
    authenticationPrompt: deps.prompts?.unlock ?? 'Unlock Medicabria',
  });

  async function savePrefs(p: Partial<Prefs>) {
    prefs = { ...prefs, ...p };
    await deps.store.setItemAsync(K_PREFS, JSON.stringify(prefs));
    emit();
  }

  async function storeRefresh(rt: string | null) {
    if (!prefs.biometricEnabled || !rt) return;
    await deps.store.setItemAsync(K_REFRESH, rt, secureAuthOpts());
  }

  async function clearLocal() {
    tokens = null;
    await deps.store.deleteItemAsync(K_REFRESH).catch(() => undefined);
  }

  async function adopt(t: TokenSet) {
    tokens = t;
    user = userFromAccessToken(t.accessToken);
    await storeRefresh(t.refreshToken);
    await savePrefs({ lastUserName: user.name || user.username || null, lastSubject: user.subject || null });
    endReason = null;
    set('signedIn');
  }

  async function doRefresh(): Promise<string | null> {
    const rt = tokens?.refreshToken;
    if (!rt) return null;
    try {
      const t = await deps.tokens.refresh(rt);
      tokens = { ...t, refreshToken: t.refreshToken ?? rt };
      user = userFromAccessToken(tokens.accessToken);
      await storeRefresh(tokens.refreshToken);
      emit();
      return tokens.accessToken;
    } catch {
      // refresh token rejected (expired, revoked, user disabled): the session is over
      await clearLocal();
      user = null;
      await savePrefs({ biometricEnabled: false });
      endReason = 'expired';
      set('signedOut');
      return null;
    }
  }

  return {
    getStatus: () => status,
    getUser: () => user,
    getPrefs: () => prefs,
    getEndReason: () => endReason,
    clearEndReason() { if (endReason !== null) { endReason = null; emit(); } },

    /**
     * The server rejected this session (a 401 that a token refresh could not fix: no refresh token, refresh rejected, or the new token
     * rejected too). Ends it with reason "expired" so the root gate shows "Your session expired — sign in again". Idempotent.
     */
    async expire() {
      if (status !== 'signedIn') return;
      await clearLocal();
      user = null;
      endReason = 'expired';
      set('signedOut');
    },
    subscribe(fn: () => void) { listeners.add(fn); return () => { listeners.delete(fn); }; },

    /** App start: read prefs; with biometrics enabled and a stored refresh token, start LOCKED (unlock needs biometrics). */
    async init() {
      try { prefs = { ...DEFAULT_PREFS, ...(JSON.parse((await deps.store.getItemAsync(K_PREFS)) ?? '{}') as Partial<Prefs>) }; } catch { prefs = { ...DEFAULT_PREFS }; }
      set(prefs.biometricEnabled ? 'locked' : 'signedOut');
    },

    /** After the Keycloak authorization-code + PKCE exchange. */
    completeLogin: (t: TokenSet) => adopt(t),

    async getAccessToken(): Promise<string | null> {
      if (status !== 'signedIn' || !tokens) return null;
      if (tokens.expiresAt - skew > now()) return tokens.accessToken;
      return this.refresh();
    },

    refresh(): Promise<string | null> {
      if (!inflight) inflight = doRefresh().finally(() => { inflight = null; });
      return inflight;
    },

    /** Inactivity / background: drop tokens from memory. With biometrics the stored refresh token allows unlock. */
    lock() {
      if (status !== 'signedIn') return;
      tokens = null;
      if (!prefs.biometricEnabled) endReason = 'inactive';
      set(prefs.biometricEnabled ? 'locked' : 'signedOut');
    },

    /** Biometric unlock: OS prompt releases the refresh token, which is then exchanged with the server. */
    async unlock(): Promise<'ok' | 'cancelled' | 'expired'> {
      if (!(deps.store.canUseBiometricAuthentication?.() ?? false)) {
        // platform cannot bind the key to user auth: gate with an explicit biometric/passcode prompt instead
        if (!(await deps.biometric.authenticate(deps.prompts?.unlock ?? 'Unlock Medicabria'))) return 'cancelled';
      }
      let rt: string | null = null;
      try { rt = await deps.store.getItemAsync(K_REFRESH, secureAuthOpts()); } catch { return 'cancelled'; }
      if (!rt) { await savePrefs({ biometricEnabled: false }); endReason = 'expired'; set('signedOut'); return 'expired'; }
      tokens = { accessToken: '', refreshToken: rt, idToken: null, expiresAt: 0 };
      status = 'signedIn';
      const at = await this.refresh();
      return at ? 'ok' : 'expired';
    },

    async setBiometric(enabled: boolean): Promise<boolean> {
      if (enabled) {
        if (!(await deps.biometric.available())) return false;
        if (!(await deps.biometric.authenticate(deps.prompts?.unlock ?? 'Unlock Medicabria'))) return false;
        await savePrefs({ biometricEnabled: true });
        await storeRefresh(tokens?.refreshToken ?? null);
        return true;
      }
      await savePrefs({ biometricEnabled: false });
      await deps.store.deleteItemAsync(K_REFRESH).catch(() => undefined);
      return true;
    },

    setAutoLockMinutes: (m: number) => savePrefs({ autoLockMinutes: m }),
    setLanguage: (l: 'en' | 'fr') => savePrefs({ language: l }),
    setDisplayPrefs: (p: Pick<Prefs, 'textSize' | 'highContrast'>) => savePrefs(p),

    /**
     * S-02 "switch user" / sign-out from the LOCK screen. Tokens are not in memory while locked, so the biometric-protected refresh
     * token is released (OS prompt), exchanged once for a fresh access token so `whileSignedIn` can make authenticated calls (push
     * unregistration), and the rotated refresh token is then revoked at Keycloak (RFC 7009), which ends the SSO session. When the
     * prompt is cancelled or the token is gone, the session ends locally only ('local'); the server session then expires by its idle
     * timeout and the push registration moves to the next user who registers this device (S-10).
     */
    async endLockedSession(whileSignedIn?: () => Promise<void>): Promise<'revoked' | 'local'> {
      let rt: string | null = null;
      if (status === 'locked') {
        let allowed = true;
        if (!(deps.store.canUseBiometricAuthentication?.() ?? false)) allowed = await deps.biometric.authenticate(deps.prompts?.unlock ?? 'Unlock Medicabria').catch(() => false);
        if (allowed) { try { rt = await deps.store.getItemAsync(K_REFRESH, secureAuthOpts()); } catch { rt = null; } }
      }
      let outcome: 'revoked' | 'local' = 'local';
      if (rt) {
        try {
          const t = await deps.tokens.refresh(rt);
          tokens = { ...t, refreshToken: t.refreshToken ?? rt };
          status = 'signedIn'; // silent: no listener sees it; only for the authenticated calls below
          if (whileSignedIn) await whileSignedIn().catch(() => undefined);
          await deps.tokens.revoke(tokens.refreshToken!);
          outcome = 'revoked';
        } catch {
          await deps.tokens.revoke(rt).catch(() => undefined);
        } finally {
          status = 'locked';
        }
      }
      await clearLocal();
      user = null;
      await savePrefs({ biometricEnabled: false, lastUserName: null, lastSubject: null });
      set('signedOut');
      return outcome;
    },

    /** Sign out: revoke the refresh token at Keycloak (ends the SSO session), wipe local secrets. */
    async logout() {
      const rt = tokens?.refreshToken;
      if (rt) await deps.tokens.revoke(rt).catch(() => undefined);
      await clearLocal();
      user = null;
      await savePrefs({ biometricEnabled: false, lastUserName: null, lastSubject: null });
    endReason = null;
      set('signedOut');
    },
  };
}
export type Session = ReturnType<typeof createSession>;
