import { router } from 'expo-router';
import { useEffect, useState, useSyncExternalStore } from 'react';
import { Switch, View } from 'react-native';
import { useApp } from '../../AppProvider';
import { Avatar, Button, Card, Field, FormSection, KeyValue, NotAvailable, ProblemView, Row, Screen, Section, Segmented, Skeleton, T, Toast } from '../../ui/components';
import { colors, space } from '../../ui/theme';
import { normaliseMsisdn } from '../format';
import { useContact, useSelection, useUpdateContact } from '../hooks';
import { usePT, type PKey } from '../strings';
import { isUnavailable } from '../ui';

const emailOk = (s: string) => s.trim() === '' || /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(s.trim());

export function MeScreen() {
  const { t } = usePT();
  const { patient, q } = useSelection();
  const contact = useContact();
  const upd = useUpdateContact();
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [address, setAddress] = useState('');
  useEffect(() => { if (contact.data) { setPhone(contact.data.phone ?? ''); setEmail(contact.data.email ?? ''); setAddress(contact.data.address ?? ''); } }, [contact.data]);
  const phoneOk = phone.trim() === '' || !!normaliseMsisdn(phone);
  const dirty = !!contact.data && (phone !== (contact.data.phone ?? '') || email !== (contact.data.email ?? '') || address !== (contact.data.address ?? ''));
  return (
    <Screen title={t('me')} onRefresh={() => { q.refetch(); contact.refetch(); }} refreshing={contact.isRefetching} footer
      actionBar={dirty ? <Button title={t('saveChanges')} haptic busy={upd.isPending} disabled={!phoneOk || !emailOk(email)}
        onPress={() => upd.mutate({ phone: phone.trim() || null, email: email.trim() || null, address: address.trim() || null })} /> : undefined}>
      {patient ? (
        <Card>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
            <Avatar name={patient.fullName} size={56} />
            <View style={{ flex: 1 }}>
              <T variant="title">{patient.fullName}</T>
              <T variant="secondary" muted>{t('clinicNumber')} {patient.clinicNumber}</T>
            </View>
          </View>
          <View style={{ marginTop: space.m }}>
            <KeyValue k={t('age')} v={`${patient.ageYears} ${t('years')}`} />
            <KeyValue k={t('sex')} v={patient.gender === 'female' || patient.gender === 'male' ? t(patient.gender as PKey) : patient.gender} last />
          </View>
        </Card>
      ) : q.isPending ? <Card><Skeleton rows={2} /></Card> : <ProblemView error={q.error} onRetry={() => q.refetch()} />}

      {upd.isSuccess && !dirty ? <Toast text={t('saved')} /> : null}
      {contact.error && !contact.data ? (isUnavailable(contact.error) ? <NotAvailable what={t('contact')} /> : <ProblemView error={contact.error} onRetry={() => contact.refetch()} />)
        : !contact.data ? <Card><Skeleton rows={3} /></Card> : (
          <FormSection title={t('contact')}>
            <Field label={t('phone')} value={phone} onChangeText={setPhone} keyboardType="phone-pad" autoComplete="tel" textContentType="telephoneNumber" error={phoneOk ? null : t('phoneInvalid')} />
            <Field label={t('email')} value={email} onChangeText={setEmail} keyboardType="email-address" autoCapitalize="none" autoComplete="email" error={emailOk(email) ? null : t('emailInvalid')} />
            <Field label={t('address')} value={address} onChangeText={setAddress} autoComplete="street-address" />
          </FormSection>
        )}
      {upd.error ? (isUnavailable(upd.error) ? <NotAvailable what={t('contact')} /> : <ProblemView error={upd.error} />) : null}

      <Section>
        <Row title={t('messages')} leading={<Avatar icon="mail-outline" tone="teal" />} onPress={() => router.push('/(patient)/messages')} />
        <Row title={t('settings')} leading={<Avatar icon="settings-outline" tone="teal" />} onPress={() => router.push('/(patient)/preferences')} last />
      </Section>
    </Screen>
  );
}

export function SettingsScreen() {
  const { t } = usePT();
  const { session, signOut } = useApp();
  const prefs = useSyncExternalStore(session.subscribe, session.getPrefs, session.getPrefs);
  const [bioMsg, setBioMsg] = useState<string | null>(null);
  async function toggleBio(v: boolean) {
    setBioMsg(null);
    const ok = await session.setBiometric(v);
    if (!ok && v) setBioMsg(t('biometricUnavailable'));
  }
  return (
    <Screen footer actionBar={<Button kind="danger" title={t('signOut')} onPress={() => { signOut(); }} />}>
      <FormSection title={t('language')}>
        <View style={{ paddingVertical: space.m }}>
          <Segmented label={t('language')} value={prefs.language ?? 'en'} onChange={(l) => session.setLanguage(l)} options={[{ value: 'en', label: 'English' }, { value: 'fr', label: 'Français' }]} />
        </View>
      </FormSection>
      <FormSection title={t('biometric')} footer={t('biometricHint')}>
        <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 56 }}>
          <T style={{ flex: 1 }}>{t('biometric')}</T>
          <Switch value={prefs.biometricEnabled} onValueChange={toggleBio} accessibilityLabel={t('biometric')} trackColor={{ true: colors.teal }} />
        </View>
        {bioMsg ? <T variant="small" style={{ color: colors.danger, marginBottom: space.s }} accessibilityLiveRegion="polite">{bioMsg}</T> : null}
      </FormSection>
      <FormSection title={t('about')}>
        <KeyValue k="Medicabria" v={t('developedBy')} />
        <KeyValue k={t('version')} v="1.0.0" last />
      </FormSection>
    </Screen>
  );
}
