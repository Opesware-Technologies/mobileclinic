/** Keycloak token endpoint calls (refresh, revoke) for the public client: no client secret, PKCE on the code exchange. */
import type { TokenEndpoint, TokenSet } from './session';

export interface OidcEndpoints { tokenEndpoint: string; revocationEndpoint: string; endSessionEndpoint?: string }

export function keycloakEndpoints(issuer: string): OidcEndpoints {
  return {
    tokenEndpoint: `${issuer}/protocol/openid-connect/token`,
    revocationEndpoint: `${issuer}/protocol/openid-connect/revoke`,
    endSessionEndpoint: `${issuer}/protocol/openid-connect/logout`,
  };
}

const form = (o: Record<string, string>) => Object.entries(o).map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');

export function tokenSetFrom(json: Record<string, unknown>, now: number): TokenSet {
  if (typeof json.access_token !== 'string') throw new Error('token response without access_token');
  return {
    accessToken: json.access_token,
    refreshToken: typeof json.refresh_token === 'string' ? json.refresh_token : null,
    idToken: typeof json.id_token === 'string' ? json.id_token : null,
    expiresAt: now + (typeof json.expires_in === 'number' ? json.expires_in : 300) * 1000,
  };
}

export function createTokenEndpoint(ep: OidcEndpoints, clientId: string, fetchImpl: typeof fetch = fetch, now: () => number = Date.now): TokenEndpoint {
  const post = (url: string, body: Record<string, string>) =>
    fetchImpl(url, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: form(body) });
  return {
    async refresh(refreshToken) {
      const res = await post(ep.tokenEndpoint, { grant_type: 'refresh_token', refresh_token: refreshToken, client_id: clientId });
      if (!res.ok) throw new Error(`refresh failed: ${res.status}`);
      return tokenSetFrom((await res.json()) as Record<string, unknown>, now());
    },
    async revoke(token) {
      await post(ep.revocationEndpoint, { token, token_type_hint: 'refresh_token', client_id: clientId });
    },
  };
}
