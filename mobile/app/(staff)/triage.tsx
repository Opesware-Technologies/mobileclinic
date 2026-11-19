import * as Haptics from 'expo-haptics';
import { router, useLocalSearchParams } from 'expo-router';
import { useRef, useState } from 'react';
import { Switch, View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { paths } from '../../src/api/endpoints';
import type { Vitals } from '../../src/api/types';
import { useI18n } from '../../src/i18n';
import { submitOrQueue } from '../../src/offline/submit';
import { VITAL_PLAUSIBILITY, vitalProblem, type VitalKey } from '../../src/offline/vitalsLimits';
import { Avatar, Button, Card, Field, FormSection, ProblemView, Screen, Segmented, T, Toast, useWide } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { colors, space } from '../../src/ui/theme';

const KEYS: VitalKey[] = ['systolicBp', 'diastolicBp', 'heartRate', 'respiratoryRate', 'temperatureC', 'spO2Percent', 'bloodGlucoseMgDl', 'weightKg'];
type Unit = 'hours' | 'days' | 'weeks' | 'months';

export default function Triage() {
  const { t, lang } = useI18n();
  const { api, queue, online } = useApp();
  const wide = useWide();
  const { patientId, label } = useLocalSearchParams<{ patientId: string; label?: string }>();
  const [reason, setReason] = useState('');
  const [durationValue, setDurationValue] = useState('');
  const [unit, setUnit] = useState<Unit>('days');
  const [pain, setPain] = useState('');
  const [priorMed, setPriorMed] = useState(false);
  const [vals, setVals] = useState<Partial<Record<VitalKey, string>>>({});
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  // one key per form submission, reused if the nurse taps again after an error
  const key = useRef(newIdempotencyKey());

  const problems = Object.fromEntries(KEYS.map((k) => [k, vitalProblem(k, vals[k] ?? '', lang)]));
  const painN = Number(pain);
  const painBad = pain !== '' && (!Number.isInteger(painN) || painN < 0 || painN > 10);
  const durN = Number(durationValue);
  const durBad = durationValue !== '' && (!Number.isInteger(durN) || durN < 0);
  const valid = reason.trim() && durationValue !== '' && !durBad && pain !== '' && !painBad && KEYS.every((k) => !problems[k]);

  async function submit() {
    setBusy(true); setErr(null);
    const vitals: Partial<Vitals> = {};
    KEYS.forEach((k) => { if (vals[k]) (vitals as Record<string, number>)[k] = Number(vals[k]); });
    const body = {
      patientId: String(patientId), reasonForVisit: reason.trim(), durationValue: durN, durationUnit: unit,
      tookPriorMedication: priorMed, painScore: painN, vitals: Object.keys(vitals).length ? vitals : null,
    };
    try {
      const r = await submitOrQueue({
        online, queue, kind: 'triage', path: paths.nursingPreconsults, body, idempotencyKey: key.current,
        label: `${t('triage')}${label ? ` · ${label}` : ''}`, send: (p, b, k) => api.create(p, b, k),
      });
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
      setDone(r.kind === 'sent' ? t('savedSent') : t('savedQueued'));
      key.current = newIdempotencyKey();
    } catch (e) {
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error).catch(() => undefined);
      setErr(e);
    } finally { setBusy(false); }
  }

  if (done) {
    return (
      <Screen actionBar={<Button title={t('queueTitle')} onPress={() => router.back()} />}>
        <Toast text={done} tone="success" />
        <T variant="secondary" muted>{t('acuityServer')}</T>
      </Screen>
    );
  }

  return (
    <RequireScreen id="triage">
      <Screen actionBar={<Button title={t('submit')} onPress={submit} disabled={!valid} busy={busy} haptic />}>
        {label ? (
          <Card style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
            <Avatar name={label.replace(/^\S+\s/, '')} size={44} />
            <View style={{ flex: 1 }}><T variant="heading">{label}</T><T variant="secondary" muted>{t('patientId')}: {String(patientId)}</T></View>
          </Card>
        ) : null}
        <FormSection title={t('reasonForVisit')}>
          <Field label={t('reasonForVisit')} value={reason} onChangeText={setReason} />
          <View style={{ flexDirection: wide ? 'row' : 'column', gap: space.m }}>
            <View style={{ flex: 1 }}><Field label={t('duration')} keyboardType="number-pad" value={durationValue} onChangeText={setDurationValue} error={durBad ? (lang === 'fr' ? 'Saisissez un nombre entier.' : 'Enter a whole number.') : null} /></View>
            <View style={{ flex: 2, marginBottom: space.m }}>
              <T variant="label" style={{ marginBottom: space.xs }}>{t('unit')}</T>
              <Segmented label={t('unit')} value={unit} onChange={setUnit} options={(['hours', 'days', 'weeks', 'months'] as Unit[]).map((u) => ({ value: u, label: t(u) }))} />
            </View>
          </View>
          <Field label={t('painScore')} keyboardType="number-pad" value={pain} onChangeText={setPain} error={painBad ? '0–10' : null} />
          <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 44 }}>
            <T style={{ flex: 1 }}>{t('priorMedication')}</T>
            <Switch value={priorMed} onValueChange={setPriorMed} accessibilityLabel={t('priorMedication')} trackColor={{ true: colors.teal }} />
          </View>
        </FormSection>
        <FormSection title={t('vitals')} footer={t('acuityServer')}>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', columnGap: space.m }}>
            {KEYS.map((k) => (
              <View key={k} style={{ flexBasis: wide ? '22%' : '46%', flexGrow: 1 }}>
                <Field label={t(`v_${k}`)} unit={VITAL_PLAUSIBILITY[k].unit} hint={`${VITAL_PLAUSIBILITY[k].min}–${VITAL_PLAUSIBILITY[k].max}`} value={vals[k] ?? ''}
                  keyboardType={VITAL_PLAUSIBILITY[k].integer ? 'number-pad' : 'decimal-pad'}
                  onChangeText={(v) => setVals((s) => ({ ...s, [k]: v.replace(',', '.') }))} error={problems[k]} />
              </View>
            ))}
          </View>
        </FormSection>
        {err ? <ProblemView error={err} /> : null}
      </Screen>
    </RequireScreen>
  );
}
