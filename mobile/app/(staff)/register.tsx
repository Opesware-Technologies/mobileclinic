import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { toProblemInfo } from '../../src/api/problem';
import { useI18n } from '../../src/i18n';
import { Button, Field, FormSection, ProblemView, Screen, Segmented, Stepper, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { space } from '../../src/ui/theme';
import { useFt } from '../../src/flows/strings';
import { useDraft } from '../../src/flows/useDraft';
import { intRangeError } from '../../src/flows/validation';

const EMPTY = { fullName: '', age: '', gender: 'female', phone: '', village: '', allergies: '' };
/** Plausibility bound for an age in years (data-entry guard, not a clinical rule). */
const AGE = { min: 0, max: 130, unitKey: 'yearsShort' as const };

/**
 * Two-step registration (identity, contact) with step progress, "*" on required fields, translated range errors with units, and an encrypted
 * on-device draft (restored on return, cleared on success). One Idempotency-Key per registration, reused on retry.
 */
export default function Register() {
  const { t, lang } = useI18n();
  const ft = useFt();
  const { ep, user, facilityId } = useApp();
  const qc = useQueryClient();
  const [step, setStep] = useState(0);
  const draft = useDraft('patientRegister', EMPTY);
  const f = draft.value;
  const key = useRef(newIdempotencyKey());
  const set = (k: keyof typeof EMPTY) => (v: string) => draft.update((s) => ({ ...s, [k]: v }));
  const ageN = Number(f.age);
  const ageErr = intRangeError(f.age, AGE, lang);
  const m = useMutation({
    mutationFn: () => ep.registerPatient({
      facilityId: facilityId ?? user?.facilityIds[0] ?? null, fullName: f.fullName.trim(), age: ageN, gender: f.gender as 'female' | 'male' | 'other',
      phone: f.phone.trim(), village: f.village.trim(), knownAllergies: f.allergies.split(',').map((s) => s.trim()).filter(Boolean), chronicConditions: [],
    }, key.current),
    onSuccess: async (p) => { await draft.clear(); qc.invalidateQueries({ queryKey: ['patients'] }); router.replace(`/(staff)/patient/${p.id}`); },
  });
  const fe = m.error ? toProblemInfo(m.error).fieldErrors : undefined;
  const step1 = !!f.fullName.trim() && f.age !== '' && !ageErr;
  const step2 = !!f.phone.trim() && !!f.village.trim();
  const req = { required: true, requiredText: ft('required').toLowerCase() };

  const action = step === 0
    ? <Button title={t('next')} onPress={() => setStep(1)} disabled={!step1} />
    : (
      <>
        <Button kind="secondary" title={t('back')} onPress={() => setStep(0)} style={{ flexGrow: 0 }} />
        <Button title={t('registerPatient')} onPress={() => m.mutate()} disabled={!step2} busy={m.isPending} haptic />
      </>
    );

  return (
    <RequireScreen id="patientRegister">
      <Screen actionBar={action}>
        <Stepper steps={[t('identity'), t('contact')]} current={step} />
        <T variant="small" muted>{ft('requiredHint')}</T>
        {draft.restored ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
            <T variant="small" muted style={{ flex: 1, minWidth: 180 }}>{ft('draftRestored')}</T>
            <Button kind="secondary" compact title={ft('discardDraft')} onPress={() => { draft.discard(); setStep(0); }} />
          </View>
        ) : null}
        {step === 0 ? (
          <FormSection title={t('identity')}>
            <Field {...req} label={t('fullName')} value={f.fullName} onChangeText={set('fullName')} autoComplete="off" textContentType="name" error={fe?.fullName} forceError={!!fe?.fullName} />
            <Field {...req} label={t('age')} unit={ft('yearsShort')} value={f.age} onChangeText={set('age')} keyboardType="number-pad" error={ageErr ?? fe?.age} forceError={!!ageErr || !!fe?.age} />
            <View style={{ marginBottom: space.l }}>
              <Segmented label={`${t('gender')} *`} value={f.gender} onChange={set('gender')} options={[{ value: 'female', label: t('female') }, { value: 'male', label: t('male') }, { value: 'other', label: t('other') }]} />
            </View>
          </FormSection>
        ) : (
          <FormSection title={t('contact')}>
            <Field {...req} label={t('phone')} value={f.phone} onChangeText={set('phone')} keyboardType="phone-pad" textContentType="telephoneNumber" error={fe?.phone} forceError={!!fe?.phone} />
            <Field {...req} label={t('village')} value={f.village} onChangeText={set('village')} error={fe?.village} forceError={!!fe?.village} />
            <Field label={t('allergies')} value={f.allergies} onChangeText={set('allergies')} hint="Penicillin, …" />
          </FormSection>
        )}
        {m.error ? <ProblemView error={m.error} /> : null}
      </Screen>
    </RequireScreen>
  );
}
