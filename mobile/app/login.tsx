/**
 * Native in-app sign-in (no browser): identifier (phone with country code / staff ID / email) + password, or a passkey; then a 6-digit
 * authenticator code (or first-time 2FA enrolment) when the server asks for it. Talks to the broker at /api/v1/auth/native (contract v1,
 * src/auth/native/api.ts) with PKCE, and hands the tokens to the existing session manager (src/auth/session.ts: refresh token in
 * SecureStore only with biometric unlock, rotation, wipe rules unchanged). The form is ALWAYS the main sign-in. Below it: an optional
 * "Sign in with the Medicabria website" link (Keycloak browser + PKCE, EXPO_PUBLIC_BROWSER_SIGNIN=1) and "Try a demo" (on-device demo
 * session with synthetic data, src/demo/demo.ts).
 */
import { oauthErrorText } from '../src/auth/oauthErrors';
import Ionicons from '@expo/vector-icons/Ionicons';
import { useEffect, useMemo, useRef, useState, useSyncExternalStore, type ComponentRef } from 'react';
import { KeyboardAvoidingView, Linking, Platform, ScrollView, StyleSheet, TextInput, View, useWindowDimensions } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { nativeAuth, startDemoSession, useApp } from '../src/AppProvider';
import { BrowserSignIn } from '../src/auth/native/BrowserSignIn';
import { DEFAULT_COUNTRY, detectIdentifier, identifierLooksValid, normaliseIdentifier, type Country } from '../src/auth/native/identifier';
import { createLoginController, type LoginError } from '../src/auth/native/loginMachine';
import { platformPasskey } from '../src/auth/native/passkey';
import { createPkce } from '../src/auth/native/pkce';
import { useLT, waitText, type LoginKey } from '../src/auth/native/strings';
import { BrandMark, ClinicCodeField, IdentifierField, LangToggle, OtpBoxes, PasswordField, SelectField } from '../src/auth/native/ui';
import { experienceFor, type AppRole } from '../src/auth/roles';
import { DEVELOPED_BY, SHOW_DEMO_PICKER, SHOW_WEBSITE_SIGNIN_LINK } from '../src/config';
import { DEMO_FACILITY_TYPES, DEMO_LOGIN_STEP, DEMO_ROLES } from '../src/demo/demo';
import type { FacilityType } from '../src/workspace/types';
import { KAV_BEHAVIOR } from '../src/ui/keyboard';
import { useI18n } from '../src/i18n';
import { Button, T } from '../src/ui/components';
import { QRCode } from '../src/ui/patterns';
import { colors, radius, shadow, space, WIDE_BREAKPOINT } from '../src/ui/theme';

export default function Login() {
  const { t: ti } = useI18n();
  const { t, lang } = useLT();
  const { session, user, signOut, online } = useApp();
  const insets = useSafeAreaInsets();
  const { width, height } = useWindowDimensions();
  const tablet = width >= WIDE_BREAKPOINT;
  const compact = width < 360;

  const ctl = useMemo(() => createLoginController({ api: nativeAuth, pkce: createPkce, passkey: platformPasskey, complete: (tok) => session.completeLogin(tok) }), [session]);
  const st = useSyncExternalStore(ctl.subscribe, ctl.getState, ctl.getState);

  const [identifier, setIdentifier] = useState('');
  const [country, setCountry] = useState<Country>(DEFAULT_COUNTRY);
  const [password, setPassword] = useState('');
  const [clinic, setClinic] = useState('');
  const [demoRole, setDemoRole] = useState<AppRole>('clinician');
  const [demoType, setDemoType] = useState<FacilityType>('hospital');
  const [demoBusy, setDemoBusy] = useState(false);
  const staffId = detectIdentifier(identifier) === 'staffId';
  const [otp, setOtp] = useState('');
  const [now, setNow] = useState(() => Date.now());
  const pwRef = useRef<ComponentRef<typeof TextInput>>(null);
  const unsupported = user && experienceFor(user.roles) === 'unsupported';

  // countdown while rate-limited / locked
  useEffect(() => {
    if (!st.retryAt) return;
    const iv = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(iv);
  }, [st.retryAt]);
  // screenshots only: walk to the OTP / enrolment step with synthetic credentials
  useEffect(() => {
    if (!DEMO_LOGIN_STEP) return;
    const h = setTimeout(() => { ctl.signIn('MB-DEMO', DEMO_LOGIN_STEP === 'enroll' ? 'enroll' : 'demo'); }, 0);
    return () => clearTimeout(h);
  }, [ctl]);
  const waiting = st.retryAt !== null && now < st.retryAt;
  // a wrong code clears the boxes so the next one can be typed straight away
  const verify = async (code: string) => {
    await ctl.submitOtp(code);
    const after = ctl.getState();
    if (after.error === 'otpInvalid' || after.step !== 'otp') setOtp('');
    if (after.step === 'done' || after.step === 'credentials') setPassword('');
  };
  const signInNow = async (id: string) => {
    await ctl.signIn(id, password, staffId ? clinic : undefined);
    if (ctl.getState().step === 'done') setPassword('');
  };

  const canSubmit = identifierLooksValid(identifier, country) && password.length > 0 && !waiting;
  const submit = () => { if (canSubmit) signInNow(normaliseIdentifier(identifier, country).value); };

  const errorText = (e: LoginError | null): string | null => {
    if (!e) return null;
    if (!online && e !== 'rateLimited' && e !== 'locked') return t('errNetwork'); // NetInfo says the phone is offline
    if (e === 'rateLimited') return st.retryAt && waiting ? t('errRateLimited', { time: waitText(st.retryAt, now, t) }) : t('errRateLimitedNoTime');
    if (e === 'locked') return st.retryAt && waiting ? t('errLocked', { time: waitText(st.retryAt, now, t) }) : t('errLockedNoTime');
    const map: Record<Exclude<LoginError, 'rateLimited' | 'locked'>, LoginKey> = {
      server: 'errGeneric', generic: 'errGeneric', otpInvalid: 'errOtp', expired: 'errExpired', network: 'errNetwork', unavailable: 'errUnavailable', passkeyUnavailable: 'errPasskeyUnavailable',
    };
    if (e === 'server') return oauthErrorText(st.errorCode, lang);
    return t(map[e]);
  };
  const [browserErr, setBrowserErr] = useState<string | null>(null);
  const err = errorText(st.error);

  const body = (() => {
    if (unsupported) {
      return (
        <>
          <ErrorLine text={ti('unsupportedRole')} />
          <Button title={ti('signOut')} onPress={signOut} />
        </>
      );
    }
    if (st.step === 'otp' || st.step === 'otpEnroll') {
      const enroll = st.step === 'otpEnroll' && st.enrollment;
      return (
        <>
          <T variant="title" accessibilityRole="header" style={{ color: colors.navy }}>{enroll ? t('enrollTitle') : t('otpTitle')}</T>
          <T muted style={{ marginTop: space.xs, marginBottom: space.xl }}>{enroll ? t('enrollSub') : t('otpSub')}</T>
          {enroll ? (
            <View style={{ alignItems: 'center', gap: space.m, marginBottom: space.xl }}>
              <QRCode value={st.enrollment!.otpauthUri} size={compact ? 168 : 196} label={t('enrollQr')} />
              <T variant="small" muted>{t('enrollManual')}</T>
              <T selectable num style={s.secret} accessibilityLabel={`${t('enrollManual')}: ${st.enrollment!.secret.split('').join(' ')}`}>{groupKey(st.enrollment!.secret)}</T>
              {Platform.OS !== 'web' ? <Button kind="tertiary" compact title={t('enrollOpen')} onPress={() => { Linking.openURL(st.enrollment!.otpauthUri).catch(() => undefined); }} /> : null}
            </View>
          ) : null}
          <OtpBoxes value={otp} onChange={(v) => { setOtp(v); if (st.error) ctl.clearError(); }} onComplete={(c) => { verify(c); }} disabled={st.busy !== null} error={st.error === 'otpInvalid'} />
          {err ? <ErrorLine text={err} /> : null}
          <Button title={st.busy ? t('signingIn') : t('verify')} busy={st.busy === 'otp'} disabled={otp.length !== 6} onPress={() => { verify(otp); }} haptic />
          <Button kind="tertiary" title={t('useOtherAccount')} onPress={() => { setOtp(''); ctl.back(); }} style={{ marginTop: space.s }} />
        </>
      );
    }
    return (
      <>
        <IdentifierField value={identifier} onChange={(v) => { setIdentifier(v); if (st.error && !waiting) ctl.clearError(); }}
          country={country} onCountry={setCountry} onSubmit={() => pwRef.current?.focus()} editable={st.busy === null} />
        {staffId ? <ClinicCodeField value={clinic} onChange={setClinic} onSubmit={() => pwRef.current?.focus()} editable={st.busy === null} /> : null}
        <PasswordField value={password} onChange={(v) => { setPassword(v); if (st.error && !waiting) ctl.clearError(); }} onSubmit={submit} inputRef={pwRef} editable={st.busy === null} />
        {err ? <ErrorLine text={err} /> : null}
        <Button title={st.busy === 'password' ? t('signingIn') : t('signIn')} busy={st.busy === 'password'} disabled={!canSubmit || st.busy !== null} onPress={submit} haptic />
        <View style={s.orRow} accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
          <View style={s.orLine} /><T variant="small" muted>{t('or')}</T><View style={s.orLine} />
        </View>
        <Button kind="secondary" icon="key-outline" title={t('passkey')} accessibilityHint={t('passkeyHint')} busy={st.busy === 'passkey'}
          disabled={st.busy !== null || waiting} onPress={() => ctl.signInWithPasskey()} />
        {SHOW_WEBSITE_SIGNIN_LINK ? (
          <View style={s.website} testID="website-signin">
            {/* Keycloak browser + PKCE; refresh is routed back to Keycloak by azp (routing.ts) */}
            <BrowserSignIn kind="tertiary" title={t('browserFallback')} onError={(code) => setBrowserErr(oauthErrorText(code, lang))} />
            {browserErr ? <ErrorLine text={browserErr} /> : null}
            <T variant="small" muted style={{ textAlign: 'center' }}>{t('browserHelp')}</T>
          </View>
        ) : null}
      </>
    );
  })();

  return (
    <KeyboardAvoidingView style={{ flex: 1, backgroundColor: colors.bg }} behavior={KAV_BEHAVIOR}>
      <ScrollView keyboardShouldPersistTaps="handled" contentInsetAdjustmentBehavior="never"
        contentContainerStyle={[s.scroll, { paddingTop: insets.top + space.m, paddingBottom: insets.bottom + space.l, minHeight: height, paddingHorizontal: compact ? space.l : space.xl }]}>
        <View style={s.topBar}>
          <LangToggle lang={lang} onChange={(l) => { session.setLanguage(l); }} />
        </View>
        <View style={[s.column, tablet && s.columnTablet]}>
          <View style={[s.brand, compact && { marginBottom: space.xl }]}>
            <BrandMark width={compact ? 72 : tablet ? 104 : 88} />
            <T variant="largeTitle" style={[s.wordmark, compact && { fontSize: 30, lineHeight: 36 }]} accessibilityRole="header">Medicabria</T>
            {st.step === 'credentials' && !unsupported ? <T muted style={{ textAlign: 'center' }}>{t('welcomeSub')}</T> : null}
          </View>
          <View style={[s.card, tablet && s.cardTablet, compact && { padding: space.l }]}>{body}</View>
          {st.step === 'credentials' && !unsupported && SHOW_DEMO_PICKER ? (
            <View style={[s.card, s.demoCard, tablet && s.cardTablet, compact && { padding: space.l }]} testID="demo-section">
              <T variant="heading" accessibilityRole="header" style={{ color: colors.navy }}>{t('demoTitle')}</T>
              <T variant="secondary" muted style={{ marginTop: space.xs, marginBottom: space.m }}>{t('demoSub')}</T>
              <SelectField label={t('demoRole')} pickTitle={t('demoRolePick')} value={demoRole} onChange={setDemoRole} testID="demo-role"
                options={DEMO_ROLES.map((r) => ({ value: r.role, label: lang === 'fr' ? r.fr : r.en }))} />
              <SelectField label={t('demoFacilityType')} pickTitle={t('demoFacilityTypePick')} value={demoType} onChange={setDemoType} testID="demo-facility-type"
                options={DEMO_FACILITY_TYPES.map((f) => ({ value: f.type, label: lang === 'fr' ? f.fr : f.en }))} />
              <Button kind="secondary" icon="flask-outline" title={t('demoStart')} accessibilityHint={t('demoStartHint')} busy={demoBusy} disabled={demoBusy || st.busy !== null}
                onPress={async () => { setDemoBusy(true); try { await startDemoSession(demoRole, demoType); } finally { setDemoBusy(false); } }} />
            </View>
          ) : null}
          {st.step === 'credentials' && !unsupported ? (
            <View style={s.secure}>
              <Ionicons name="lock-closed-outline" size={14} color={colors.textMuted} />
              <T variant="small" muted style={{ flexShrink: 1, textAlign: 'center' }}>{t('secureNote')}</T>
            </View>
          ) : null}
        </View>
        <T variant="small" muted style={s.footer}>{DEVELOPED_BY}</T>
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

function ErrorLine({ text }: { text: string }) {
  return (
    <View style={s.error} accessibilityRole="alert" accessibilityLiveRegion="assertive">
      <Ionicons name="alert-circle" size={18} color={colors.danger} />
      <T variant="secondary" style={{ color: colors.danger, flex: 1 }}>{text}</T>
    </View>
  );
}

/** "JBSW Y3DP EHPK 3PXP" for manual entry. */
const groupKey = (k: string) => k.replace(/\s+/g, '').replace(/(.{4})/g, '$1 ').trim();

const s = StyleSheet.create({
  scroll: { flexGrow: 1, alignItems: 'center' },
  topBar: { width: '100%', maxWidth: 960, flexDirection: 'row', justifyContent: 'flex-end' },
  column: { flex: 1, width: '100%', maxWidth: 440, justifyContent: 'center', paddingVertical: space.xl },
  columnTablet: { maxWidth: 480 },
  brand: { alignItems: 'center', gap: space.s, marginBottom: space.xxl },
  wordmark: { color: colors.navy, marginTop: space.m, textAlign: 'center' },
  card: { backgroundColor: colors.surface, borderRadius: radius.card, borderWidth: 1, borderColor: colors.hairline, padding: space.xl, ...shadow.card },
  cardTablet: { padding: space.xxl },
  orRow: { flexDirection: 'row', alignItems: 'center', gap: space.m, marginVertical: space.l },
  orLine: { flex: 1, height: StyleSheet.hairlineWidth, backgroundColor: colors.border },
  error: { flexDirection: 'row', alignItems: 'flex-start', gap: space.s, marginBottom: space.l },
  secure: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: space.xs, marginTop: space.l, paddingHorizontal: space.s },
  secret: { fontSize: 17, letterSpacing: 1.5, color: colors.navy, fontWeight: '600', textAlign: 'center' },
  footer: { textAlign: 'center', marginTop: space.l },
  website: { marginTop: space.l, gap: space.xs, alignItems: 'stretch' },
  demoCard: { marginTop: space.l },
});
