import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { paths } from '../../src/api/endpoints';
import type { EmarNotGivenRequest, EmarTask, EmarWitnessGrant } from '../../src/api/types';
import { useI18n } from '../../src/i18n';
import { submitOrQueue } from '../../src/offline/submit';
import { Avatar, Badge, Button, Empty, Field, ProblemView, QueryView, Row, Screen, Section, Segmented, T, Toast } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { BedsideScanner } from '../../src/emar/BedsideScanner';
import { administerBody, missingStep, type Bedside } from '../../src/emar/administerBody';
import { PatientBanner, bannerFrom } from '../../src/ui/PatientBanner';
import { canOpen } from '../../src/auth/roles';
import { SyncBanner } from '../../src/ui/SyncBanner';
import { space } from '../../src/ui/theme';

const REASONS: EmarNotGivenRequest['reasonCode'][] = ['patient_refused', 'clinical_hold', 'patient_npo', 'drug_unavailable', 'patient_off_unit', 'adverse_reaction_suspected', 'other'];

/** C-03: rows name the patient (from the server banner), never the raw internal id. */
function usePatientLabel(patientId: string): string {
  const { ep } = useApp();
  const { t } = useI18n();
  const b = useQuery({ queryKey: ['banner', patientId], queryFn: () => ep.banner(patientId) });
  return b.data ? `${b.data.fullName} · ${b.data.mrn}` : t('emarPatient');
}

function TaskRow({ task, onPress }: { task: EmarTask; onPress: () => void }) {
  const { t } = useI18n();
  const label = usePatientLabel(task.patientId);
  return <Row priority={task.withinWindow === false ? 'urgent' : undefined} leading={<Avatar icon="medkit-outline" tone="teal" />} title={new Date(task.scheduledAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })} subtitle={label}
    right={task.withinWindow === false ? <Badge text={t('overdue')} tone="warning" /> : <Badge text={t('due')} tone="info" />} onPress={onPress} />;
}

function Administer({ task, onDone }: { task: EmarTask; onDone: (msg: string) => void }) {
  const { t } = useI18n();
  const { ep, api, queue, online } = useApp();
  const order = useQuery({ queryKey: ['emarOrder', task.orderId], queryFn: () => ep.emarOrder(task.orderId) });
  const banner = useQuery({ queryKey: ['banner', task.patientId], queryFn: () => ep.banner(task.patientId) });
  const safety = useQuery({ queryKey: ['emarSafety', task.id], queryFn: () => ep.emarSafety(task.id) });
  const [scanning, setScanning] = useState<'band' | 'med' | null>(null);
  const [bandCode, setBandCode] = useState<string | null>(null);
  const [manualId, setManualId] = useState(false);
  const [manualIdReason, setManualIdReason] = useState('');
  const [idsConfirmed, setIdsConfirmed] = useState(false);
  const [productBarcode, setProductBarcode] = useState<string | null>(null);
  const [manualMed, setManualMed] = useState(false);
  const [manualMedReason, setManualMedReason] = useState('');
  const [witnessId, setWitnessId] = useState('');
  const [witnessPin, setWitnessPin] = useState('');
  const [witness, setWitness] = useState<EmarWitnessGrant | null>(null);
  const [late, setLate] = useState('');
  const [allergyReason, setAllergyReason] = useState('');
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
  const witnessM = useMutation({
    mutationFn: () => ep.emarWitness(task.id, witnessId.trim(), witnessPin, newIdempotencyKey()),
    onSuccess: (g) => { setWitness(g); setWitnessPin(''); },
    onError: () => setWitnessPin(''),
  });

  return (
    <QueryView q={order}>{({ order: o }) => {
      const bedside: Bedside = { bandCode: manualId ? null : bandCode, manualIdReason: manualId ? manualIdReason : '', idsConfirmed, productBarcode: manualMed ? null : productBarcode,
        manualMedReason: manualMed ? manualMedReason : '', witnessToken: witness?.witnessToken ?? null, lateReason: late, allergyReason };
      const s = safety.data;
      const missing = missingStep(bedside, s, task.withinWindow === false);
      async function give() {
        setBusy(true); setErr(null);
        const body = administerBody(o, task.patientId, bedside);
        try {
          const r = await submitOrQueue({ online, queue, kind: 'emar_administer', path: paths.emarAdminister(task.id), body, idempotencyKey: key.current,
            label: `${o.drugName} ${o.doseValue} ${o.doseUnit}`, send: (p, b, k) => api.create(p, b, k) });
          Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
          onDone(r.kind === 'sent' ? t('savedSent') : t('savedQueued'));
        } catch (e) { setErr(e); Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error).catch(() => undefined); } finally { setBusy(false); }
      }
      return (
        <View style={{ gap: space.s }}>
          {banner.data ? <PatientBanner p={bannerFrom(banner.data)} /> : banner.error ? <ProblemView error={banner.error} /> : null}
          <T variant="heading">{o.drugName} · {o.doseValue} {o.doseUnit} · {o.route}</T>
          {s?.highAlert ? <Badge text={`${t('emarHighAlert')}${s.highAlertLabel ? ` (${s.highAlertLabel})` : ''}`} tone="danger" /> : null}
          {s?.allergyLevel === 'stop' ? <Badge text={`${t('emarAllergyStop')} ${s.allergyMatches.join(', ')}`} tone="danger" /> : null}
          {s?.allergyLevel === 'warning' ? <Badge text={`${t('emarAllergyWarning')}: ${s.allergyMatches.join(', ')}`} tone="warning" /> : null}
          {safety.error ? <ProblemView error={safety.error} /> : null}
          <Segmented label={t('status')} value={mode} onChange={setMode} options={[{ value: 'give', label: t('administer') }, { value: 'not', label: t('notGiven') }]} />
          {mode === 'give' ? (
            <>
              {/* 1. right patient: wristband scan resolved by the server, or manual identification with a reason (audited) */}
              {scanning === 'band' ? <BedsideScanner kind="band" onCancel={() => setScanning(null)} onScanned={(d) => { setBandCode(d.trim()); setManualId(false); setScanning(null); }} />
                : bandCode && !manualId ? <Badge text={t('emarBandScanned')} tone="success" />
                : <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.xs }}>
                    <Button compact icon="scan-outline" title={t('emarScanBand')} onPress={() => setScanning('band')} style={{ flexGrow: 0 }} />
                    <Button compact kind="secondary" title={t('emarManualId')} onPress={() => setManualId(true)} style={{ flexGrow: 0 }} />
                  </View>}
              {manualId ? <Field label={t('emarManualIdReason')} value={manualIdReason} onChangeText={setManualIdReason} maxLength={300} /> : null}
              {/* 2. two identifiers confirmed with the patient against the banner */}
              <Button compact kind={idsConfirmed ? 'primary' : 'secondary'} icon={idsConfirmed ? 'checkmark-circle' : 'ellipse-outline'}
                title={idsConfirmed ? t('emarIdsConfirmed') : t('emarConfirmIds')} onPress={() => setIdsConfirmed(!idsConfirmed)} />
              {/* 3. right drug: the pack barcode, matched to the order by the server */}
              {scanning === 'med' ? <BedsideScanner kind="med" onCancel={() => setScanning(null)} onScanned={(d) => { setProductBarcode(d); setManualMed(false); setScanning(null); }} />
                : productBarcode && !manualMed ? (
                  <View style={{ flexDirection: 'row', gap: space.xs, alignItems: 'center' }}>
                    <Badge text={t('emarMedScanned')} tone="success" />
                    <Button compact kind="secondary" title={t('emarRescan')} onPress={() => setScanning('med')} style={{ flexGrow: 0 }} />
                  </View>)
                : <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.xs }}>
                    <Button compact icon="barcode-outline" title={t('emarScanMed')} onPress={() => setScanning('med')} style={{ flexGrow: 0 }} />
                    <Button compact kind="secondary" title={t('emarManualMed')} onPress={() => setManualMed(true)} style={{ flexGrow: 0 }} />
                  </View>}
              {manualMed ? <Field label={t('emarManualMedReason')} value={manualMedReason} onChangeText={setManualMedReason} maxLength={300} /> : null}
              {s?.allergyLevel === 'warning' ? <Field label={t('emarAllergyReason')} value={allergyReason} onChangeText={setAllergyReason} maxLength={300} /> : null}
              {/* 4. high-alert: the second checker types their own PIN; the server returns a one-time token */}
              {s?.highAlert ? (witness ? <Badge text={`${t('emarWitnessed')} ${witness.witnessUserId}`} tone="success" /> : (
                <View style={{ gap: space.xs }}>
                  <Field label={t('emarWitnessId')} value={witnessId} onChangeText={setWitnessId} autoCapitalize="none" autoCorrect={false} />
                  <Field label={t('emarWitnessPin')} value={witnessPin} onChangeText={setWitnessPin} secureTextEntry keyboardType="number-pad" maxLength={12} autoComplete="off" />
                  {witnessM.error ? <ProblemView error={witnessM.error} /> : null}
                  <Button kind="secondary" title={t('emarWitnessConfirm')} onPress={() => witnessM.mutate()} busy={witnessM.isPending} disabled={!witnessId.trim() || witnessPin.length < 6} />
                </View>)) : null}
              {task.withinWindow === false ? <Field label={t('lateReason')} value={late} onChangeText={setLate} /> : null}
              {err ? <ProblemView error={err} /> : null}
              <Button title={t('administer')} onPress={give} disabled={missing !== null} busy={busy} haptic />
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

/** C-07: each checker sets their own PIN once (current PIN to change it); it is verified only by the server. */
function WitnessPinSetup() {
  const { t } = useI18n();
  const { ep } = useApp();
  const [open, setOpen] = useState(false);
  const [pin, setPin] = useState('');
  const [cur, setCur] = useState('');
  const m = useMutation({ mutationFn: () => ep.setWitnessPin(pin, cur || null), onSuccess: () => { setPin(''); setCur(''); setOpen(false); } });
  if (!open) return <Button compact kind="secondary" icon="key-outline" title={t('emarSetPin')} onPress={() => setOpen(true)} style={{ alignSelf: 'flex-start' }} />;
  return (
    <View style={{ gap: space.xs }}>
      <Field label={t('emarCurrentPin')} value={cur} onChangeText={setCur} secureTextEntry keyboardType="number-pad" maxLength={12} />
      <Field label={t('emarNewPin')} value={pin} onChangeText={setPin} secureTextEntry keyboardType="number-pad" maxLength={12} />
      {m.error ? <ProblemView error={m.error} /> : null}
      {m.isSuccess ? <Toast text={t('emarPinSaved')} /> : null}
      <Button title={t('confirm')} onPress={() => m.mutate()} busy={m.isPending} disabled={!/^\d{6,12}$/.test(pin)} />
    </View>
  );
}

export default function Emar() {
  const { t } = useI18n();
  const { ep, user } = useApp();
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
        {canOpen(user?.roles ?? [], 'emar') && (user?.roles ?? []).some((r) => r === 'clinician' || r === 'triage_nurse' || r === 'pharmacist') ? <WitnessPinSetup /> : null}
        <Section title={t('emarDue')}>
          <QueryView q={q}>{(tasks) => tasks.length === 0 ? <Empty text={t('noResults')} /> : <>{tasks.map((task) => (
            <View key={task.id}>
              <TaskRow task={task} onPress={() => { setOpen(open === task.id ? null : task.id); setMsg(null); }} />
              {open === task.id ? <View style={{ paddingVertical: space.m }}><Administer task={task} onDone={(m) => { setMsg(m); setOpen(null); qc.invalidateQueries({ queryKey: ['emar'] }); }} /></View> : null}
            </View>
          ))}</>}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
