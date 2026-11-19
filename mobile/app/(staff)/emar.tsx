import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { paths } from '../../src/api/endpoints';
import type { EmarNotGivenRequest, EmarTask } from '../../src/api/types';
import { useI18n } from '../../src/i18n';
import { submitOrQueue } from '../../src/offline/submit';
import { Avatar, Badge, Button, Empty, Field, ProblemView, QueryView, Row, Screen, Section, Segmented, T, Toast } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { awaitScan } from '../../src/ui/scanBus';
import { canOpen } from '../../src/auth/roles';
import { router } from 'expo-router';
import { SyncBanner } from '../../src/ui/SyncBanner';
import { space } from '../../src/ui/theme';

const REASONS: EmarNotGivenRequest['reasonCode'][] = ['patient_refused', 'clinical_hold', 'patient_npo', 'drug_unavailable', 'patient_off_unit', 'adverse_reaction_suspected', 'other'];

function Administer({ task, onDone }: { task: EmarTask; onDone: (msg: string) => void }) {
  const { t } = useI18n();
  const { ep, api, queue, online, user } = useApp();
  const order = useQuery({ queryKey: ['emarOrder', task.orderId], queryFn: () => ep.emarOrder(task.orderId) });
  const [scanned, setScanned] = useState('');
  const [checker, setChecker] = useState('');
  const [late, setLate] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<unknown>(null);
  const [mode, setMode] = useState<'give' | 'not'>('give');
  const [reason, setReason] = useState<EmarNotGivenRequest['reasonCode']>('patient_refused');
  const [note, setNote] = useState('');
  const key = useRef(newIdempotencyKey());
  const notGiven = useMutation({
    mutationFn: () => ep.emarNotGiven(task.id, { status: reason === 'patient_refused' ? 'refused' : reason === 'clinical_hold' ? 'held' : 'omitted', reasonCode: reason, note: note || null }),
    onSuccess: () => onDone(t('savedSent')),
  });

  return (
    <QueryView q={order}>{({ order: o }) => {
      const patientMatches = scanned.trim() !== '' && scanned.trim() === task.patientId;
      async function give() {
        setBusy(true); setErr(null);
        const body = { patientId: scanned.trim(), drugCode: o.drugCode, doseValue: o.doseValue, doseUnit: o.doseUnit, route: o.route,
          secondCheckerId: checker.trim() || null, lateReason: late.trim() || null };
        try {
          const r = await submitOrQueue({ online, queue, kind: 'emar_administer', path: paths.emarAdminister(task.id), body, idempotencyKey: key.current,
            label: `${o.drugName} ${o.doseValue} ${o.doseUnit}`, send: (p, b, k) => api.create(p, b, k) });
          Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
          onDone(r.kind === 'sent' ? t('savedSent') : t('savedQueued'));
        } catch (e) { setErr(e); Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error).catch(() => undefined); } finally { setBusy(false); }
      }
      return (
        <View style={{ gap: space.s }}>
          <T variant="heading">{o.drugName} · {o.doseValue} {o.doseUnit} · {o.route}</T>
          <Segmented label={t('status')} value={mode} onChange={setMode} options={[{ value: 'give', label: t('administer') }, { value: 'not', label: t('notGiven') }]} />
          {mode === 'give' ? (
            <>
              {canOpen(user?.roles ?? [], 'wristbandScan') ? (
                <Button kind="secondary" compact icon="scan-outline" title={t('scanWristband')} style={{ alignSelf: 'flex-start', marginBottom: space.m }}
                  onPress={() => { awaitScan(setScanned); router.push({ pathname: '/(staff)/scan', params: { return: '1' } }); }} />
              ) : null}
              <Field label={t('scanConfirm')} value={scanned} onChangeText={setScanned} autoCapitalize="none" autoCorrect={false}
                error={scanned.trim() && !patientMatches ? (t('patientId') + ' ≠') : null} forceError={!!scanned.trim() && !patientMatches} />
              <Field label={t('secondChecker')} value={checker} onChangeText={setChecker} autoCapitalize="none" hint={t('highAlert')} />
              {task.withinWindow === false ? <Field label={t('lateReason')} value={late} onChangeText={setLate} /> : null}
              {err ? <ProblemView error={err} /> : null}
              <Button title={t('administer')} onPress={give} disabled={!patientMatches || (task.withinWindow === false && !late.trim())} busy={busy} haptic />
            </>
          ) : (
            <>
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.xs }}>
                {REASONS.map((r) => <Button compact key={r} kind={r === reason ? 'primary' : 'secondary'} title={r.replace(/_/g, ' ')} onPress={() => setReason(r)} style={{ flexGrow: 0 }} />)}
              </View>
              <Field label={t('notes')} value={note} onChangeText={setNote} />
              {notGiven.error ? <ProblemView error={notGiven.error} /> : null}
              <Button title={t('confirm')} onPress={() => notGiven.mutate()} busy={notGiven.isPending} disabled={reason === 'other' && !note.trim()} haptic />
            </>
          )}
        </View>
      );
    }}</QueryView>
  );
}

export default function Emar() {
  const { t } = useI18n();
  const { ep } = useApp();
  const qc = useQueryClient();
  const [open, setOpen] = useState<string | null>(null);
  const [msg, setMsg] = useState<string | null>(null);
  const [in4h] = useState(() => new Date(Date.now() + 4 * 3600_000).toISOString());
  const q = useQuery({ queryKey: ['emar', 'due'], queryFn: () => ep.emarDue(in4h) });
  return (
    <RequireScreen id="emar">
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <SyncBanner />
        {msg ? <Toast text={msg} /> : null}
        <Section title={t('emarDue')}>
          <QueryView q={q}>{(tasks) => tasks.length === 0 ? <Empty text={t('noResults')} /> : <>{tasks.map((task) => (
            <View key={task.id}>
              <Row priority={task.withinWindow === false ? 'urgent' : undefined} leading={<Avatar icon="medkit-outline" tone="teal" />} title={new Date(task.scheduledAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })} subtitle={`${t('patientId')}: ${task.patientId}`}
                right={task.withinWindow === false ? <Badge text={t('overdue')} tone="warning" /> : <Badge text={t('due')} tone="info" />}
                onPress={() => { setOpen(open === task.id ? null : task.id); setMsg(null); }} />
              {open === task.id ? <View style={{ paddingVertical: space.m }}><Administer task={task} onDone={(m) => { setMsg(m); setOpen(null); qc.invalidateQueries({ queryKey: ['emar'] }); }} /></View> : null}
            </View>
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
