import { View } from 'react-native';
import { useI18n } from '../i18n';
import { formatDate } from '../ui/format';
import { Badge, Card, Field, FormSection, Segmented, T } from '../ui/components';
import { colors, space } from '../ui/theme';
import { bandTone, CONSCIOUSNESS, flowProblem, n2t, O2_DEVICES, trendPoints, type News2, type ObservationsDraft, type Tone } from './news2';

const TONE_COLOR: Record<Tone, string> = { success: colors.success, warning: colors.warning, danger: colors.danger, neutral: colors.textMuted };

/** Explicit NEWS2 inputs on the triage form: ACVPU, oxygen yes/no (+ device and flow), SpO2 scale, pregnancy status. No default is pre-selected. */
export function News2Inputs({ d, onChange }: { d: ObservationsDraft; onChange: (d: ObservationsDraft) => void }) {
  const { lang } = useI18n();
  const s = (k: Parameters<typeof n2t>[1]) => n2t(lang, k);
  const set = (p: Partial<ObservationsDraft>) => onChange({ ...d, ...p });
  const flowErr = flowProblem(d.o2Flow);
  return (
    <FormSection title={s('news2Inputs')} footer={s('inputsHint')}>
      <T variant="label" style={{ marginBottom: space.xs }}>{s('consciousness')}</T>
      <Segmented label={s('consciousness')} value={(d.consciousness ?? '') as string} onChange={(v) => set({ consciousness: v as ObservationsDraft['consciousness'] })}
        options={CONSCIOUSNESS.map((c) => ({ value: c, label: `${c} · ${s(`c_${c}`)}` }))} />
      <T variant="label" style={{ marginTop: space.m, marginBottom: space.xs }}>{s('supplementalO2')}</T>
      <Segmented label={s('supplementalO2')} value={d.onSupplementalO2 == null ? '' : d.onSupplementalO2 ? 'yes' : 'no'}
        onChange={(v) => set(v === 'yes' ? { onSupplementalO2: true } : { onSupplementalO2: false, o2Device: null, o2Flow: '' })}
        options={[{ value: 'no', label: s('no') }, { value: 'yes', label: s('yes') }]} />
      {d.onSupplementalO2 ? (
        <View style={{ marginTop: space.m }}>
          <T variant="label" style={{ marginBottom: space.xs }}>{s('o2Device')}</T>
          <Segmented label={s('o2Device')} value={(d.o2Device ?? '') as string} onChange={(v) => set({ o2Device: v as ObservationsDraft['o2Device'] })}
            options={O2_DEVICES.map((x) => ({ value: x, label: s(`d_${x}`) }))} />
          <Field label={s('o2Flow')} unit="L/min" keyboardType="decimal-pad" value={d.o2Flow} onChangeText={(v) => set({ o2Flow: v.replace(',', '.') })} error={flowErr ? s(flowErr) : null} />
        </View>
      ) : null}
      <T variant="label" style={{ marginTop: space.m, marginBottom: space.xs }}>{s('spo2Scale')}</T>
      <Segmented label={s('spo2Scale')} value={(d.spo2Scale ?? '') as string} onChange={(v) => set({ spo2Scale: v as ObservationsDraft['spo2Scale'] })}
        options={[{ value: 'SCALE_1', label: s('scale1') }, { value: 'SCALE_2', label: s('scale2') }]} />
      <T variant="label" style={{ marginTop: space.m, marginBottom: space.xs }}>{s('pregnancy')}</T>
      <Segmented label={s('pregnancy')} value={(d.pregnancyStatus ?? '') as string} onChange={(v) => set({ pregnancyStatus: v as ObservationsDraft['pregnancyStatus'] })}
        options={[{ value: 'NOT_PREGNANT', label: s('notPregnant') }, { value: 'PREGNANT', label: s('pregnant') }]} />
    </FormSection>
  );
}

/** Server NEWS2 result shown right after save: score, band, red parameters, the clinic's escalation action text, notification status. */
export function News2Result({ n }: { n: News2 | null | undefined }) {
  const { lang } = useI18n();
  const s = (k: Parameters<typeof n2t>[1]) => n2t(lang, k);
  if (!n) return null;
  if (n.status !== 'computed') {
    return (
      <Card title={s('notComputed')}>
        <T variant="secondary" muted testID="news2-reason">{n.reason ?? ''}</T>
      </Card>
    );
  }
  const tone = bandTone(n);
  return (
    <Card title={s('score')} right={<Badge text={s(`band_${n.triggerCode ?? 'LOW'}`)} tone={tone} />}>
      <View accessible accessibilityLabel={`${s('score')} ${n.score}, ${s(`band_${n.triggerCode ?? 'LOW'}`)}`}>
        <T variant="largeTitle" num style={{ color: TONE_COLOR[tone] }} testID="news2-score">{String(n.score)}</T>
      </View>
      {n.redParameters.length ? <T variant="secondary">{s('redParams')}: {n.redParameters.join(', ')}</T> : null}
      <T variant="label" style={{ marginTop: space.m }}>{s('escalation')}</T>
      <T testID="news2-escalation">{n.escalationResponder ? `${n.escalationResponder} · ${n.escalationResponseTime ?? ''}` : s('escalationUnset')}</T>
      {n.responsibleClinicianNotified ? <T variant="secondary" style={{ marginTop: space.s, color: colors.tealText }}>{s('notified')}</T> : null}
      <T variant="small" muted style={{ marginTop: space.s }}>{n.notice}</T>
    </Card>
  );
}

/** NEWS2 trend on the chart Vitals tab: one column per stored evaluation, height = score, colour = band (also written, never colour alone). */
export function News2Trend({ items }: { items: { recordedAt?: string; news2?: News2 | null }[] }) {
  const { lang } = useI18n();
  const pts = trendPoints(items);
  const max = Math.max(1, ...pts.map((p) => p.score));
  return (
    <Card title={n2t(lang, 'trend')}>
      {pts.length === 0 ? <T variant="secondary" muted>{n2t(lang, 'noTrend')}</T> : (
        <View accessibilityRole="image" accessibilityLabel={`${n2t(lang, 'trend')}: ${pts.map((p) => `${formatDate(p.at, lang, 'dateTime')} ${p.score}`).join('; ')}`}
          style={{ flexDirection: 'row', alignItems: 'flex-end', gap: space.xs, height: 120, borderBottomWidth: 1, borderBottomColor: colors.hairline }}>
          {pts.map((p) => (
            <View key={p.at} style={{ flex: 1, alignItems: 'center', justifyContent: 'flex-end', height: '100%' }}>
              <T variant="small" num>{p.score}</T>
              <View style={{ width: '70%', minHeight: 2, height: `${(p.score / max) * 80}%`, backgroundColor: TONE_COLOR[p.tone], borderRadius: 3 }} />
            </View>
          ))}
        </View>
      )}
    </Card>
  );
}

