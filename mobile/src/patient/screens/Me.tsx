import { router } from 'expo-router';
import { featureOn } from '../../api/capabilities';
import { useState, useSyncExternalStore } from 'react';
import { Switch, View } from 'react-native';
import { useApp } from '../../AppProvider';
import { Avatar, Button, Card, Field, FormSection, KeyValue, NotAvailable, ProblemView, Row, Screen, Section, Segmented, Skeleton, T, Toast } from '../../ui/components';
import { colors, space } from '../../ui/theme';
import { normaliseMsisdn } from '../format';
import { useContact, useSelection, useUpdateContact } from '../hooks';
import { usePT, type PKey } from '../strings';
import { isUnavailable, LeadIcon } from '../ui';
import { useST } from '../../shell/strings';
import { notifText } from '../../notifications/strings';
import { DisplaySettings } from '../../ui/DisplaySettings';
import { PortalEmergencyContacts } from '../../flows/PortalEmergencyContacts';


export function MeScreen() {
  const { t, lang } = usePT();
  const st = useST().t;
  const { patient, q } = useSelection();
  const contact = useContact();
  const upd = useUpdateContact();
  const [f, setF] = useState({ phone: '', village: '', region: '', emergencyContact: '' });
  const set = (k: keyof typeof f) => (v: string) => setF((x) => ({ ...x, [k]: v }));
  const base = { phone: contact.data?.phone ?? '', village: contact.data?.village ?? '', region: contact.data?.region ?? '', emergencyContact: contact.data?.emergencyContact ?? '' };
  // load the server values into the form once per fetched record (state adjusted during render, not in an effect)
  const [loadedFrom, setLoadedFrom] = useState<unknown>(null);
  if (contact.data && loadedFrom !== contact.data) { setLoadedFrom(contact.data); setF(base); }
  const phoneOk = f.phone.trim() === '' || !!normaliseMsisdn(f.phone);
  const dirty = !!contact.data && (Object.keys(f) as (keyof typeof f)[]).some((k) => f[k] !== base[k]);
  const save = () => upd.mutate({
    phone: f.phone.trim() ? normaliseMsisdn(f.phone) : null, village: f.village.trim() || null, region: f.region.trim() || null,
    emergencyContact: f.emergencyContact.trim() || null, preferredLanguage: contact.data?.preferredLanguage ?? null, version: contact.data?.version,
  });
  return (
    <Screen title={t('me')} onRefresh={() => { q.refetch(); contact.refetch(); }} refreshing={contact.isRefetching} footer
      actionBar={dirty ? <Button title={t('saveChanges')} haptic busy={upd.isPending} disabled={!phoneOk} onPress={save} /> : undefined}>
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
            <Field label={t('phone')} value={f.phone} onChangeText={set('phone')} keyboardType="phone-pad" autoComplete="tel" textContentType="telephoneNumber" error={phoneOk ? null : t('phoneInvalid')} />
            <Field label={t('village')} value={f.village} onChangeText={set('village')} autoComplete="postal-address-locality" />
            <Field label={t('region')} value={f.region} onChangeText={set('region')} autoComplete="postal-address-region" />
            <Field label={t('emergencyContact')} value={f.emergencyContact} onChangeText={set('emergencyContact')} hint={`${t('phone')} · ${t('contact')}`} />
          </FormSection>
        )}
      <PortalEmergencyContacts />
      {upd.error ? (isUnavailable(upd.error) ? <NotAvailable what={t('contact')} /> : <ProblemView error={upd.error} />) : null}

      {featureOn('portalMessages') ? <Section title={notifText(lang, 'grpMyCare')}>
        <Row title={t('messages')} leading={<LeadIcon name="mail-outline" />} onPress={() => router.push('/(patient)/messages')} last />
      </Section> : null}
      <Section title={notifText(lang, 'grpAccount')}>
        <Row title={t('settings')} leading={<LeadIcon name="settings-outline" />} onPress={() => router.push('/(patient)/preferences')} />
        <Row title={st('privacyRights')} leading={<LeadIcon name="shield-checkmark-outline" />} onPress={() => router.push('/consent/rights')} />
        <Row title={st('help')} leading={<LeadIcon name="help-circle-outline" />} onPress={() => router.push('/help')} />
        <Row title={t('about')} leading={<LeadIcon name="information-circle-outline" />} onPress={() => router.push('/about')} last />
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
      <DisplaySettings />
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
