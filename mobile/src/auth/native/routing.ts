/**
 * One session, two possible token issuers: the native broker (default) and, behind EXPO_PUBLIC_BROWSER_SIGNIN=1, the Keycloak public
 * client (browser + PKCE fallback). Refresh/revoke must go back to whoever issued the refresh token. Keycloak refresh tokens are JWTs whose
 * `azp` names the client; the broker's client is `medicabria-native-broker`. The claim is read WITHOUT verification and only used for
 * routing: the issuer itself validates the token. Opaque or unreadable tokens go to the broker (the default sign-in).
 */
import { decodeJwtPayload } from '../../lib/jwt';
import type { TokenEndpoint } from '../session';

export function issuerOf(refreshToken: string, keycloakClientId: string): 'keycloak' | 'broker' {
  try {
    const azp = decodeJwtPayload(refreshToken).azp;
    return azp === keycloakClientId ? 'keycloak' : 'broker';
  } catch { return 'broker'; }
}

export function routingTokenEndpoint(broker: TokenEndpoint, keycloak: TokenEndpoint, keycloakClientId: string): TokenEndpoint {
  const pick = (rt: string) => (issuerOf(rt, keycloakClientId) === 'keycloak' ? keycloak : broker);
  return {
    refresh: (rt) => pick(rt).refresh(rt),
    revoke: (rt) => pick(rt).revoke(rt),
  };
}
