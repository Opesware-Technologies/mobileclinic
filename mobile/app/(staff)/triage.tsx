import { useQuery } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { useLocalSearchParams } from 'expo-router';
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
import { bannerFrom, PatientBanner } from '../../src/ui/PatientBanner';
import { News2Inputs, News2Result } from '../../src/news2/News2View';
import { draftComplete, emptyDraft, n2t, toObservations, type News2, type ObservationsDraft } from '../../src/news2/news2';
import { colors, space } from '../../src/ui/theme';
import { NextStep } from '../../src/flow/ui';

const KEYS: VitalKey[] = ['systolicBp', 'diastolicBp', 'heartRate', 'respiratoryRate', 'temperatureC', 'spO2Percent', 'bloodGlucoseMgDl', 'weightKg'];
type Unit = 'hours' | 'days' | 'weeks' | 'months';

export default function Triage() {
  const { t, lang } = useI18n();
  const { api, ep, queue, online } = useApp();
  const wide = useWide();
  const { patientId, label, ticketId } = useLocalSearchParams<{ patientId: string; label?: string; ticketId?: string }>();
  const [reason, setReason] = useState('');
  const [durationValue, setDurationValue] = useState('');
  const [unit, setUnit] = useState<Unit>('days');
  const [pain, setPain] = useState('');
  const [priorMed, setPriorMed] = useState(false);
  const [vals, setVals] = useState<Partial<Record<VitalKey, string>>>({});
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const [obs, setObs] = useState<ObservationsDraft>(emptyDraft());
  const [news2, setNews2] = useState<News2 | null>(null);
  const [identityOk, setIdentityOk] = useState(false);
  // C-11/C-20: the banner (name + clinic number, DOB when provided, allergies) comes from the server, never from the URL label
  const bn = useQuery({ queryKey: ['banner', String(patientId)], queryFn: () => ep.banner(String(patientId)), retry: false, enabled: !!patientId });
  // one key per form submission, reused if the nurse taps again after an error
  const key = useRef(newIdempotencyKey());

  const problems = Object.fromEntries(KEYS.map((k) => [k, vitalProblem(k, vals[k] ?? '', lang)]));
  const painN = Number(pain);
  const painBad = pain !== '' && (!Number.isInteger(painN) || painN < 0 || painN > 10);
  const durN = Number(durationValue);
  const durBad = durationValue !== '' && (!Number.isInteger(durN) || durN < 0);
  const valid = reason.trim() && durationValue !== '' && !durBad && pain !== '' && !painBad && KEYS.every((k) => !problems[k])
    && identityOk && (!Object.values(vals).some(Boolean) || draftComplete(obs));

  async function submit() {
    setBusy(true); setErr(null);
    const vitals: Partial<Vitals> = {};
    KEYS.forEach((k) => { if (vals[k]) (vitals as Record<string, number>)[k] = Number(vals[k]); });
    const body = {
      patientId: String(patientId), reasonForVisit: reason.trim(), durationValue: durN, durationUnit: unit,
      tookPriorMedication: priorMed, painScore: painN, vitals: Object.keys(vitals).length ? vitals : null,
      observations: Object.keys(vitals).length ? toObservations(obs) : null,
    };
    try {
      const r = await submitOrQueue({
        online, queue, kind: 'triage', path: paths.nursingPreconsults, body, idempotencyKey: key.current,
        label: `${t('triage')}${label ? ` · ${label}` : ''}`, send: (p, b, k) => api.create(p, b, k),
      });
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
      setNews2(r.kind === 'sent' ? ((r.result as { news2?: News2 | null } | undefined)?.news2 ?? null) : null);
      setDone(r.kind === 'sent' ? t('savedSent') : `${t('savedQueued')} ${n2t(lang, 'queuedNoScore')}`);
      key.current = newIdempotencyKey();
    } catch (e) {
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error).catch(() => undefined);
      setErr(e);
    } finally { setBusy(false); }
  }

  if (done) {
    return (
      <Screen>
        <Toast text={done} tone="success" />
        <News2Result n={news2} />
        <T variant="secondary" muted>{t('acuityServer')}</T>
        {/* P1-3: a clear next step instead of a dead end (send to doctor / another service point / keep in queue) */}
        <NextStep patientId={String(patientId)} ticketId={ticketId ?? null} />
      </Screen>
    );
  }

  return (
    <RequireScreen id="triage">
      <Screen actionBar={<Button title={t('submit')} onPress={submit} disabled={!valid} busy={busy} haptic />}>
        {bn.data ? <PatientBanner p={bannerFrom(bn.data)} /> : bn.error ? <ProblemView error={bn.error} /> : label ? (
          <Card style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
            <Avatar name={label.replace(/^\S+\s/, '')} size={44} />
            <View style={{ flex: 1 }}><T variant="heading">{label}</T><T variant="secondary" muted>{t('patientId')}: {String(patientId)}</T></View>
          </Card>
        ) : null}
        <Card>
          <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 44, gap: space.m }}>
            <T style={{ flex: 1 }}>{n2t(lang, 'identityConfirm')}</T>
            <Switch testID="identity-confirm" value={identityOk} onValueChange={setIdentityOk} disabled={!bn.data} accessibilityLabel={n2t(lang, 'identity')} trackColor={{ true: colors.teal }} />
          </View>
        </Card>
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
        {Object.values(vals).some(Boolean) ? <News2Inputs d={obs} onChange={setObs} /> : null}
        {err ? <ProblemView error={err} /> : null}
      </Screen>
    </RequireScreen>
  );
}
