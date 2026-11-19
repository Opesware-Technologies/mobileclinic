import * as AuthSession from 'expo-auth-session';
import * as WebBrowser from 'expo-web-browser';
import { Image } from 'react-native';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../src/AppProvider';
import { tokenSetFrom } from '../src/auth/oidc';
import { experienceFor } from '../src/auth/roles';
import { KEYCLOAK_CLIENT_ID, KEYCLOAK_ISSUER, REDIRECT_URI, BRAND_FOOTER } from '../src/config';
import { useI18n } from '../src/i18n';
import { Button, Card, Screen, T } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';

WebBrowser.maybeCompleteAuthSession();

export default function Login() {
  const { t } = useI18n();
  const { session, user, signOut, setAuthInProgress } = useApp();
  const discovery = AuthSession.useAutoDiscovery(KEYCLOAK_ISSUER);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const redirectUri = AuthSession.makeRedirectUri({ scheme: 'medicabria', path: 'auth', native: REDIRECT_URI });
  const [request, , promptAsync] = AuthSession.useAuthRequest(
    { clientId: KEYCLOAK_CLIENT_ID, redirectUri, scopes: ['openid', 'profile'], usePKCE: true, responseType: AuthSession.ResponseType.Code,
      extraParams: { prompt: 'login' } },
    discovery,
  );
  const unsupported = user && experienceFor(user.roles) === 'unsupported';

  useEffect(() => () => setAuthInProgress(false), [setAuthInProgress]);

  async function signIn() {
    if (!request || !discovery) return;
    setBusy(true); setError(null); setAuthInProgress(true);
    try {
      const res = await promptAsync();
      if (res.type !== 'success') { if (res.type === 'error') setError(t('signInFailed')); return; }
      const tok = await AuthSession.exchangeCodeAsync(
        { clientId: KEYCLOAK_CLIENT_ID, code: res.params.code!, redirectUri, extraParams: { code_verifier: request.codeVerifier ?? '' } },
        discovery,
      );
      await session.completeLogin(tokenSetFrom({ access_token: tok.accessToken, refresh_token: tok.refreshToken, id_token: tok.idToken, expires_in: tok.expiresIn }, Date.now()));
    } catch {
      setError(t('signInFailed'));
    } finally {
      setBusy(false); setAuthInProgress(false);
    }
  }

  return (
    <Screen>
      <View style={{ alignItems: 'center', marginTop: space.xxl * 2, marginBottom: space.xl }}>
        <Image source={require('../assets/icon.png')} style={{ width: 96, height: 96, borderRadius: 22 }} accessibilityIgnoresInvertColors accessibilityLabel="Medicabria" />
        <T variant="title" style={{ marginTop: space.l, color: colors.navy }}>{t('appName')}</T>
      </View>
      <Card style={{ maxWidth: 480, width: '100%', alignSelf: 'center' }}>
        {unsupported ? <T style={{ marginBottom: space.m, color: colors.danger }}>{t('unsupportedRole')}</T> : null}
        <T muted style={{ marginBottom: space.l }}>{t('signInHint')}</T>
        {error ? <T style={{ color: colors.danger, marginBottom: space.m }} accessibilityRole="alert">{error}</T> : null}
        {unsupported
          ? <Button title={t('signOut')} onPress={signOut} />
          : <Button title={busy ? t('signingIn') : t('signIn')} busy={busy} disabled={!request} onPress={signIn} haptic />}
      </Card>
      <T variant="small" muted style={{ textAlign: 'center', marginTop: space.xl }}>{BRAND_FOOTER}</T>
    </Screen>
  );
}
