import { useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp, useQueueState } from '../../src/AppProvider';
import { heldTaskIds } from '../../src/offline/queue';
import { ConfirmSheet } from '../../src/ui/ConfirmSheet';
import type { StringKey } from '../../src/i18n/strings';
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

/** Bedside clock read at the moment of the action (C-05). */
const bedsideNow = () => Date.now();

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
  const ngKey = useRef(newIdempotencyKey());
  const [confirmNg, setConfirmNg] = useState(false);
  const [ngBusy, setNgBusy] = useState(false);
  const [ngErr, setNgErr] = useState<unknown>(null);
  // C-08: not-given goes through the offline queue with its own Idempotency-Key; the server derives the status from the reason; the bedside time is kept (C-05).
  async function recordNotGiven(label: string) {
    setNgBusy(true); setNgErr(null);
    const eventAt = bedsideNow();
    try {
      const r = await submitOrQueue({ online, queue, kind: 'emar_not_given', path: paths.emarNotGiven(task.id), idempotencyKey: ngKey.current, label, eventAt, refId: task.id,
        body: { reasonCode: reason, note: note.trim() || null, recordedAt: new Date(eventAt).toISOString() }, send: (p, b, k) => api.create(p, b, k) });
      setConfirmNg(false);
      onDone(r.kind === 'sent' ? t('savedSent') : t('savedQueued'));
    } catch (e) { setNgErr(e); setConfirmNg(false); } finally { setNgBusy(false); }
  }

  return (
    <QueryView q={order}>{({ order: o }) => {
      const patientMatches = scanned.trim() !== '' && scanned.trim() === task.patientId;
      async function give() {
        setBusy(true); setErr(null);
        const givenAt = bedsideNow();   // C-05: the bedside time travels with the record; the server judges the window against it
        const body = { patientId: scanned.trim(), drugCode: o.drugCode, doseValue: o.doseValue, doseUnit: o.doseUnit, route: o.route,
          secondCheckerId: checker.trim() || null, lateReason: late.trim() || null, givenAt: new Date(givenAt).toISOString() };
        try {
          const r = await submitOrQueue({ online, queue, kind: 'emar_administer', path: paths.emarAdminister(task.id), body, idempotencyKey: key.current,
            label: `${o.drugName} ${o.doseValue} ${o.doseUnit}`, eventAt: givenAt, refId: task.id, send: (p, b, k) => api.create(p, b, k) });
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
                {REASONS.map((r) => <Button compact key={r} kind={r === reason ? 'primary' : 'secondary'} title={t(`reason_${r}` as StringKey)} onPress={() => setReason(r)} style={{ flexGrow: 0 }} />)}
              </View>
              <Field label={t('notes')} value={note} onChangeText={setNote} />
              {ngErr ? <ProblemView error={ngErr} /> : null}
              <Button title={t('confirm')} onPress={() => setConfirmNg(true)} disabled={reason === 'other' && !note.trim()} haptic />
              <ConfirmSheet visible={confirmNg} title={t('notGivenConfirmTitle')} message={`${o.drugName} ${o.doseValue} ${o.doseUnit} · ${t(`reason_${reason}` as StringKey)}${note.trim() ? ` · ${note.trim()}` : ''}\n${t('notGivenConfirmMessage')}`}
                confirmLabel={t('notGiven')} destructive busy={ngBusy} onCancel={() => setConfirmNg(false)} onConfirm={() => recordNotGiven(`${t('notGiven')}: ${o.drugName} ${o.doseValue} ${o.doseUnit}`)} />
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
  // C-06: a dose recorded on this device but not yet accepted by the server is not "due": shown as waiting to sync and cannot be opened again.
  const queued = useQueueState();
  const held = heldTaskIds(queued);
  const heldLabel = (id: string) => {
    const w = queued.find((i) => i.refId === id && (i.kind === 'emar_administer' || i.kind === 'emar_not_given'));
    if (w?.status === 'failed' || w?.status === 'resolved') return t('heldNeedsAttention');
    return w?.kind === 'emar_not_given' ? t('notGivenPendingSync') : t('givenPendingSync');
  };
  return (
    <RequireScreen id="emar">
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <SyncBanner />
        {msg ? <Toast text={msg} /> : null}
        <Section title={t('emarDue')}>
          <QueryView q={q}>{(tasks) => tasks.length === 0 ? <Empty text={t('noResults')} /> : <>{tasks.map((task) => held.has(task.id) ? (
            <View key={task.id} testID={`held-${task.id}`}>
              <Row leading={<Avatar icon="time-outline" tone="teal" />} title={new Date(task.scheduledAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })} subtitle={`${t('patientId')}: ${task.patientId}`}
                right={<Badge text={heldLabel(task.id)} tone="warning" />} onPress={() => router.push('/sync')} />
            </View>
          ) : (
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
