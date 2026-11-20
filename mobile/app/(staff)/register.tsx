import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useRef, useState } from 'react';
import { Switch, View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { toProblemInfo } from '../../src/api/problem';
import { useI18n } from '../../src/i18n';
import { Button, Field, FormSection, ProblemView, Screen, Segmented, Stepper, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { space } from '../../src/ui/theme';
import { flowEndpoints, RELATIONSHIPS, type Relationship } from '../../src/flows/api';
import { flowLabel, useFt } from '../../src/flows/strings';
import { useDraft } from '../../src/flows/useDraft';
import { ageFrom, dobError, phoneOk, yearError } from '../../src/flows/validation';

type Ec = { fullName: string; phone: string; relationship: Relationship };
const NEW_EC: Ec = { fullName: '', phone: '', relationship: 'parent' };
const EMPTY = { fullName: '', dob: '', approx: false, year: '', gender: 'female', phone: '', village: '', allergies: '', contacts: [NEW_EC] as Ec[] };
const MAX_CONTACTS = 5;

/**
 * Three-step registration (identity with date of birth, contact, emergency contacts) with step progress, "*" on required fields, translated errors,
 * and an encrypted on-device draft (restored on return, cleared on success). Date of birth is required; when only an estimated year is known the
 * "approximate" switch stores that year. One or more emergency contacts (the first is primary). One Idempotency-Key per registration, reused on retry.
 */
export default function Register() {
  const { t, lang } = useI18n();
  const ft = useFt();
  const { api, user, facilityId } = useApp();
  const fe = flowEndpoints(api);
  const qc = useQueryClient();
  const [step, setStep] = useState(0);
  const draft = useDraft('patientRegister.v2', EMPTY);
  const f = draft.value;
  const key = useRef(newIdempotencyKey());
  const set = (k: 'fullName' | 'dob' | 'year' | 'gender' | 'phone' | 'village' | 'allergies') => (v: string) => draft.update((s) => ({ ...s, [k]: v }));
  const setEc = (i: number, patch: Partial<Ec>) => draft.update((s) => ({ ...s, contacts: s.contacts.map((c, j) => (j === i ? { ...c, ...patch } : c)) }));
  const dobErr = f.approx ? yearError(f.year, lang) : dobError(f.dob, lang);
  const dobValue = f.approx ? (f.year.trim() ? `${f.year.trim()}-01-01` : '') : f.dob.trim();
  const m = useMutation({
    mutationFn: () => fe.registerWithDetails({
      patient: {
        facilityId: facilityId ?? user?.facilityIds[0] ?? null, fullName: f.fullName.trim(), age: ageFrom(dobValue), gender: f.gender as 'female' | 'male' | 'other',
        phone: f.phone.trim(), village: f.village.trim(), knownAllergies: f.allergies.split(',').map((s) => s.trim()).filter(Boolean), chronicConditions: [],
      } as never,
      dateOfBirth: dobValue, dateOfBirthApproximate: f.approx,
      emergencyContacts: f.contacts.map((c, i) => ({ fullName: c.fullName.trim(), phone: c.phone.trim(), relationship: c.relationship, primary: i === 0 })),
    }, key.current),
    onSuccess: async (r) => { await draft.clear(); qc.invalidateQueries({ queryKey: ['patients'] }); router.replace(`/(staff)/patient/${r.patient.id}`); },
  });
  const pe = m.error ? toProblemInfo(m.error).fieldErrors : undefined;
  const step1 = !!f.fullName.trim() && !!dobValue && !dobErr;
  const step2 = !!f.phone.trim() && !!f.village.trim();
  const step3 = f.contacts.length > 0 && f.contacts.every((c) => c.fullName.trim() && phoneOk(c.phone));
  const req = { required: true, requiredText: ft('required').toLowerCase() };
  const steps = [t('identity'), t('contact'), ft('emergencyContacts')];
  const ok = [step1, step2, step3][step];

  const action = (
    <>
      {step > 0 ? <Button kind="secondary" title={t('back')} onPress={() => setStep(step - 1)} style={{ flexGrow: 0 }} /> : null}
      {step < 2
        ? <Button title={t('next')} onPress={() => setStep(step + 1)} disabled={!ok} />
        : <Button title={t('registerPatient')} onPress={() => m.mutate()} disabled={!step1 || !step2 || !step3} busy={m.isPending} haptic />}
    </>
  );

  return (
    <RequireScreen id="patientRegister">
      <Screen actionBar={action}>
        <Stepper steps={steps} current={step} />
        <T variant="small" muted>{ft('requiredHint')}</T>
        {draft.restored ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
            <T variant="small" muted style={{ flex: 1, minWidth: 180 }}>{ft('draftRestored')}</T>
            <Button kind="secondary" compact title={ft('discardDraft')} onPress={() => { draft.discard(); setStep(0); }} />
          </View>
        ) : null}
        {step === 0 ? (
          <FormSection title={t('identity')}>
            <Field {...req} label={t('fullName')} value={f.fullName} onChangeText={set('fullName')} autoComplete="off" textContentType="name" error={pe?.fullName} forceError={!!pe?.fullName} />
            {f.approx
              ? <Field {...req} label={ft('estimatedYear')} value={f.year} onChangeText={set('year')} keyboardType="number-pad" maxLength={4} error={dobErr} forceError={!!dobErr && f.year.length >= 4} />
              : <Field {...req} label={ft('dateOfBirth')} hint={ft('dobFormat')} placeholder={ft('dobFormat')} value={f.dob} onChangeText={set('dob')} keyboardType="numbers-and-punctuation" maxLength={10}
                  error={dobErr ?? pe?.dateOfBirth} forceError={(!!dobErr && f.dob.length >= 10) || !!pe?.dateOfBirth} />}
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m, marginBottom: space.l }}>
              <Switch value={f.approx} onValueChange={(v) => draft.update((s) => ({ ...s, approx: v }))} accessibilityLabel={ft('dobApproximate')} />
              <T style={{ flex: 1 }}>{ft('dobApproximate')}</T>
            </View>
            <View style={{ marginBottom: space.l }}>
              <Segmented label={`${t('gender')} *`} value={f.gender} onChange={set('gender')} options={[{ value: 'female', label: t('female') }, { value: 'male', label: t('male') }, { value: 'other', label: t('other') }]} />
            </View>
          </FormSection>
        ) : step === 1 ? (
          <FormSection title={t('contact')}>
            <Field {...req} label={t('phone')} value={f.phone} onChangeText={set('phone')} keyboardType="phone-pad" textContentType="telephoneNumber" error={pe?.phone} forceError={!!pe?.phone} />
            <Field {...req} label={t('village')} value={f.village} onChangeText={set('village')} error={pe?.village} forceError={!!pe?.village} />
            <Field label={t('allergies')} value={f.allergies} onChangeText={set('allergies')} hint="Penicillin, …" />
          </FormSection>
        ) : (
          <>
            {f.contacts.map((c, i) => (
              <FormSection key={i} title={`${ft('emergencyContact')} ${i + 1}${i === 0 ? ` · ${ft('primaryContact')}` : ''}`}>
                <Field {...req} label={ft('contactName')} value={c.fullName} onChangeText={(v) => setEc(i, { fullName: v })} autoComplete="off" />
                <Field {...req} label={ft('contactPhone')} value={c.phone} onChangeText={(v) => setEc(i, { phone: v })} keyboardType="phone-pad"
                  error={c.phone && !phoneOk(c.phone) ? ft('phoneInvalid') : null} />
                <View style={{ marginBottom: space.l }}>
                  <Segmented label={`${ft('relationship')} *`} value={c.relationship} onChange={(v) => setEc(i, { relationship: v })}
                    options={RELATIONSHIPS.map((r) => ({ value: r, label: flowLabel(lang, 'rel_', r) }))} />
                </View>
                {f.contacts.length > 1 ? <Button kind="secondary" compact title={ft('removeContact')} onPress={() => draft.update((s) => ({ ...s, contacts: s.contacts.filter((_, j) => j !== i) }))} /> : null}
              </FormSection>
            ))}
            {f.contacts.length < MAX_CONTACTS ? <Button kind="secondary" icon="add-outline" title={ft('addContact')} onPress={() => draft.update((s) => ({ ...s, contacts: [...s.contacts, NEW_EC] }))} /> : null}
          </>
        )}
        {m.error ? <ProblemView error={m.error} /> : null}
      </Screen>
    </RequireScreen>
  );
}
