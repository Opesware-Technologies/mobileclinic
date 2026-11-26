/**
 * SECONDARY LINK (SHOW_WEBSITE_SIGNIN_LINK, EXPO_PUBLIC_BROWSER_SIGNIN=1) under the in-app form: Keycloak sign-in in the system browser,
 * authorization code + PKCE with the CLAIMED https redirect (S-05, https://<host>/app/auth). No custom scheme on purpose: the browser
 * hands back to the app only once the server serves /.well-known/assetlinks.json (Android) / apple-app-site-association (iOS). Tokens go to the same session (refresh is routed
 * back to Keycloak by src/auth/native/routing.ts).
 */
import * as AuthSession from 'expo-auth-session';
import * as WebBrowser from 'expo-web-browser';
import { useEffect, useState } from 'react';
import { useApp } from '../../AppProvider';
import { KEYCLOAK_CLIENT_ID, KEYCLOAK_ISSUER, REDIRECT_URI } from '../../config';
import { Button } from '../../ui/components';
import { tokenSetFrom } from '../oidc';
import { oauthCodeOf } from '../oauthErrors';

WebBrowser.maybeCompleteAuthSession();

export function BrowserSignIn({ title, onError, kind = 'tertiary' }: { title: string; onError: (code: string) => void; kind?: 'primary' | 'tertiary' }) {
  const { session, setAuthInProgress } = useApp();
  const discovery = AuthSession.useAutoDiscovery(KEYCLOAK_ISSUER);
  const [busy, setBusy] = useState(false);
  const redirectUri = AuthSession.makeRedirectUri({ scheme: 'medicabria', path: 'auth', native: REDIRECT_URI });
  const [request, , promptAsync] = AuthSession.useAuthRequest(
    { clientId: KEYCLOAK_CLIENT_ID, redirectUri, scopes: ['openid', 'profile'], usePKCE: true, responseType: AuthSession.ResponseType.Code, extraParams: { prompt: 'login' } },
    discovery,
  );
  useEffect(() => () => setAuthInProgress(false), [setAuthInProgress]);

  async function signIn() {
    if (!request || !discovery) return;
    setBusy(true); setAuthInProgress(true);
    try {
      const res = await promptAsync();
      // error: Keycloak redirected back with ?error=invalid_scope&... (cancel / dismiss = the user closed the browser: no message)
      if (res.type !== 'success') { if (res.type === 'error') onError(oauthCodeOf(res)); return; }
      const tok = await AuthSession.exchangeCodeAsync(
        { clientId: KEYCLOAK_CLIENT_ID, code: res.params.code!, redirectUri, extraParams: { code_verifier: request.codeVerifier ?? '' } },
        discovery,
      );
      await session.completeLogin(tokenSetFrom({ access_token: tok.accessToken, refresh_token: tok.refreshToken, id_token: tok.idToken, expires_in: tok.expiresIn }, Date.now()));
    } catch (e) {
      onError(oauthCodeOf(e)); // token exchange refused (TokenError carries the OAuth code)
    } finally {
      setBusy(false); setAuthInProgress(false);
    }
  }
  return <Button kind={kind} title={title} busy={busy} disabled={!request} onPress={signIn} />;
}
