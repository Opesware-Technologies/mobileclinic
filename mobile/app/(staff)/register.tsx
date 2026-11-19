import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { toProblemInfo } from '../../src/api/problem';
import { useI18n } from '../../src/i18n';
import { Button, Field, FormSection, ProblemView, Screen, Segmented, Stepper } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { space } from '../../src/ui/theme';

/** Two-step registration (identity, contact). One Idempotency-Key per registration, reused on retry. */
export default function Register() {
  const { t } = useI18n();
  const { ep, user, facilityId } = useApp();
  const qc = useQueryClient();
  const [step, setStep] = useState(0);
  const [f, setF] = useState({ fullName: '', age: '', gender: 'female', phone: '', village: '', allergies: '' });
  const key = useRef(newIdempotencyKey());
  const set = (k: keyof typeof f) => (v: string) => setF((s) => ({ ...s, [k]: v }));
  const ageN = Number(f.age);
  const ageBad = f.age !== '' && (!Number.isInteger(ageN) || ageN < 0 || ageN > 130);
  const m = useMutation({
    mutationFn: () => ep.registerPatient({
      facilityId: facilityId ?? user?.facilityIds[0] ?? null, fullName: f.fullName.trim(), age: ageN, gender: f.gender as 'female' | 'male' | 'other',
      phone: f.phone.trim(), village: f.village.trim(), knownAllergies: f.allergies.split(',').map((s) => s.trim()).filter(Boolean), chronicConditions: [],
    }, key.current),
    onSuccess: (p) => { qc.invalidateQueries({ queryKey: ['patients'] }); router.replace(`/(staff)/patient/${p.id}`); },
  });
  const fe = m.error ? toProblemInfo(m.error).fieldErrors : undefined;
  const step1 = !!f.fullName.trim() && f.age !== '' && !ageBad;
  const step2 = !!f.phone.trim() && !!f.village.trim();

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
        {step === 0 ? (
          <FormSection title={t('identity')}>
            <Field label={t('fullName')} value={f.fullName} onChangeText={set('fullName')} autoComplete="off" textContentType="name" error={fe?.fullName} forceError={!!fe?.fullName} />
            <Field label={t('age')} unit="y" value={f.age} onChangeText={set('age')} keyboardType="number-pad" error={ageBad ? '0–130' : fe?.age} />
            <View style={{ marginBottom: space.l }}>
              <Segmented label={t('gender')} value={f.gender} onChange={set('gender')} options={[{ value: 'female', label: t('female') }, { value: 'male', label: t('male') }, { value: 'other', label: t('other') }]} />
            </View>
          </FormSection>
        ) : (
          <FormSection title={t('contact')}>
            <Field label={t('phone')} value={f.phone} onChangeText={set('phone')} keyboardType="phone-pad" textContentType="telephoneNumber" error={fe?.phone} forceError={!!fe?.phone} />
            <Field label={t('village')} value={f.village} onChangeText={set('village')} error={fe?.village} forceError={!!fe?.village} />
            <Field label={t('allergies')} value={f.allergies} onChangeText={set('allergies')} hint="Penicillin, …" />
          </FormSection>
        )}
        {m.error ? <ProblemView error={m.error} /> : null}
      </Screen>
    </RequireScreen>
  );
}
