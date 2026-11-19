import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useRef, useState } from 'react';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { useI18n } from '../../src/i18n';
import { Button, Card, Field, ProblemView, Screen, Segmented } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { toProblemInfo } from '../../src/api/problem';

export default function Register() {
  const { t } = useI18n();
  const { ep, user, facilityId } = useApp();
  const qc = useQueryClient();
  const [f, setF] = useState({ fullName: '', age: '', gender: 'female', phone: '', village: '', allergies: '' });
  const key = useRef(newIdempotencyKey());
  const set = (k: keyof typeof f) => (v: string) => setF((s) => ({ ...s, [k]: v }));
  const ageN = Number(f.age);
  const ageBad = f.age !== '' && (!Number.isInteger(ageN) || ageN < 0 || ageN > 130);
  const m = useMutation({
    mutationFn: () => ep.registerPatient({
      facilityId: facilityId ?? user?.facilityIds[0] ?? null, fullName: f.fullName.trim(), age: ageN, gender: f.gender as 'female' | 'male' | 'other', phone: f.phone.trim(),
      village: f.village.trim(), knownAllergies: f.allergies.split(',').map((s) => s.trim()).filter(Boolean), chronicConditions: [],
    }, key.current),
    onSuccess: (p) => { qc.invalidateQueries({ queryKey: ['patients'] }); router.replace(`/(staff)/patient/${p.id}`); },
  });
  const fe = m.error ? toProblemInfo(m.error).fieldErrors : undefined;
  const valid = f.fullName.trim() && f.age !== '' && !ageBad && f.phone.trim() && f.village.trim();
  return (
    <RequireScreen id="patientRegister">
      <Screen>
        <Card>
          <Field label={t('fullName')} value={f.fullName} onChangeText={set('fullName')} autoComplete="off" error={fe?.fullName} />
          <Field label={t('age')} value={f.age} onChangeText={set('age')} keyboardType="number-pad" error={ageBad ? '0–130' : fe?.age} />
          <Segmented label={t('gender')} value={f.gender} onChange={set('gender')} options={[{ value: 'female', label: t('female') }, { value: 'male', label: t('male') }, { value: 'other', label: t('other') }]} />
          <Field label={t('phone')} value={f.phone} onChangeText={set('phone')} keyboardType="phone-pad" error={fe?.phone} style={{ marginTop: 12 }} />
          <Field label={t('village')} value={f.village} onChangeText={set('village')} error={fe?.village} />
          <Field label={t('allergies')} value={f.allergies} onChangeText={set('allergies')} />
        </Card>
        {m.error ? <ProblemView error={m.error} /> : null}
        <Button title={t('registerPatient')} onPress={() => m.mutate()} disabled={!valid} busy={m.isPending} haptic />
      </Screen>
    </RequireScreen>
  );
}
