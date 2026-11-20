import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useLocalSearchParams } from 'expo-router';
import { useRef, useState } from 'react';
import { Switch, View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { newIdempotencyKey } from '../../../src/api/client';
import type { CriticalCallInput } from '../../../src/api/endpoints';
import { canOpen } from '../../../src/auth/roles';
import { useI18n, type StringKey } from '../../../src/i18n';
import { formatDate } from '../../../src/ui/format';
import { ConfirmSheet } from '../../../src/ui/ConfirmSheet';
import { Badge, Button, Card, Field, KeyValue, ProblemView, QueryView, Screen, Section, Segmented, T } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { ResultAck } from '../../../src/ui/ResultAck';
import { space } from '../../../src/ui/theme';

/**
 * Result detail (C-12/C-13), reachable from the lab worklist, the chart Results tab, the inbox and a notification.
 * Lab technician: specimen collect/receive, release, critical-call log (who, role, time, read-back).
 * Clinician: closed-loop view (ordering clinician, covers, escalation) and acknowledgement — the server decides who may acknowledge.
 */
export default function ResultDetail() {
  const { t, lang } = useI18n();
  const { ep, user } = useApp();
  const qc = useQueryClient();
  const roles = user?.roles ?? [];
  const { id: raw } = useLocalSearchParams<{ id: string }>();
  const id = String(raw);
  const isLab = roles.includes('lab_technician');
  const isClin = roles.includes('clinician') || roles.includes('admin');
  const order = useQuery({ queryKey: ['labOrder', id], queryFn: () => ep.labOrder(id) });
  const loop = useQuery({ queryKey: ['resultLoop', id], queryFn: () => ep.resultLoop(id), enabled: isClin, retry: false });
  const calls = useQuery({ queryKey: ['criticalCalls', id], queryFn: () => ep.labCriticalCalls(id), enabled: isLab && !!order.data?.hasCriticalResult, retry: false });
  const refresh = () => { qc.invalidateQueries({ queryKey: ['labOrder', id] }); qc.invalidateQueries({ queryKey: ['resultLoop', id] }); qc.invalidateQueries({ queryKey: ['criticalCalls', id] }); qc.invalidateQueries({ queryKey: ['lab'] }); };

  const specimen = useMutation({ mutationFn: (s: 'collected' | 'received') => ep.labSpecimen(id, s), onSuccess: refresh });
  const releaseKey = useRef(newIdempotencyKey());
  const [confirmRelease, setConfirmRelease] = useState(false);
  const release = useMutation({
    mutationFn: (v: number) => ep.labRelease(id, v, releaseKey.current),
    onSuccess: () => { releaseKey.current = newIdempotencyKey(); setConfirmRelease(false); refresh(); },
  });

  const [call, setCall] = useState<CriticalCallInput>({ calledPersonName: '', calledPersonRole: '', method: 'telephone', calledAt: '', readBackConfirmed: false, note: null });
  const callKey = useRef(newIdempotencyKey());
  const logCall = useMutation({
    mutationFn: () => ep.logCriticalCall(id, { ...call, calledAt: call.calledAt || new Date().toISOString() }, callKey.current),
    onSuccess: () => { callKey.current = newIdempotencyKey(); setCall({ calledPersonName: '', calledPersonRole: '', method: 'telephone', calledAt: '', readBackConfirmed: false, note: null }); refresh(); },
  });

  return (
    <RequireScreen id="labWorklist">
      <QueryView q={order}>{(o) => (
        <Screen title={t('resultDetail')} subtitle={`${o.testName} · ${o.accessionNumber ?? ''}`} onRefresh={refresh} refreshing={order.isRefetching}>
          <Card title={o.testName} right={o.hasCriticalResult ? <Badge text={t('critical')} tone="danger" /> : <Badge text={String(o.status)} />}>
            <T variant="label">{`${o.patientName} · ${o.clinicNumber ?? ''}`}</T>
            <KeyValue k={t('specimen')} v={String(o.specimenStatus ?? '—')} />
            <KeyValue k={t('status')} v={String(o.status)} last />
            {Array.isArray(o.results) && o.results.length ? o.results.map((r, i) => (
              <KeyValue key={i} k={`${r.parameter}${r.referenceRange ? ` (${r.referenceRange})` : ''}`} v={`${r.value}${r.unit ? ` ${r.unit}` : ''}${r.flag && r.flag !== 'normal' ? ` · ${String(r.flag).toUpperCase()}` : ''}`} num last={i === o.results!.length - 1} />
            )) : null}
            {o.interpretation ? <T muted>{String(o.interpretation)}</T> : null}
          </Card>

          {isLab ? (
            <Section title={t('specimen')}>
              {specimen.error ? <ProblemView error={specimen.error} /> : null}
              {release.error ? <ProblemView error={release.error} /> : null}
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
                {o.specimenStatus === 'pending_collection' ? <Button kind="secondary" icon="water-outline" title={t('collect')} busy={specimen.isPending} onPress={() => specimen.mutate('collected')} /> : null}
                {o.specimenStatus === 'collected' ? <Button kind="secondary" icon="archive-outline" title={t('receive')} busy={specimen.isPending} onPress={() => specimen.mutate('received')} /> : null}
                {o.status === 'in_progress' && Array.isArray(o.results) && o.results.length ? <Button icon="send-outline" title={t('release')} onPress={() => setConfirmRelease(true)} /> : null}
              </View>
              <ConfirmSheet visible={confirmRelease} title={t('release')} message={t('confirmRelease')} confirmLabel={t('release')} busy={release.isPending}
                onConfirm={() => release.mutate(o.version)} onCancel={() => setConfirmRelease(false)} />
            </Section>
          ) : null}

          {o.hasCriticalResult && (isLab || loop.data) ? (
            <Section title={t('criticalCalls')} right={<Badge text={(loop.data?.communicated ?? calls.data?.items.some((c) => c.readBackConfirmed)) ? t('communicated') : t('notCommunicated')}
              tone={(loop.data?.communicated ?? calls.data?.items.some((c) => c.readBackConfirmed)) ? 'success' : 'warning'} />}>
              {(loop.data?.communications ?? calls.data?.items ?? []).map((c) => (
                <KeyValue key={c.id} k={`${c.calledPersonName} (${c.calledPersonRole}) · ${t(`method_${c.method}` as StringKey)}`}
                  v={`${formatDate(c.calledAt, lang, 'dateTime')} · ${c.readBackConfirmed ? t('readBack') : t('readBackNo')}`} />
              ))}
              {isLab ? (
                <View style={{ gap: space.s }}>
                  <Field label={t('calledPerson')} value={call.calledPersonName} onChangeText={(v) => setCall({ ...call, calledPersonName: v })} />
                  <Field label={t('calledRole')} value={call.calledPersonRole} onChangeText={(v) => setCall({ ...call, calledPersonRole: v })} />
                  <Segmented label={t('callMethod')} value={call.method} onChange={(m) => setCall({ ...call, method: m })}
                    options={(['telephone', 'in_person', 'secure_message'] as const).map((m) => ({ value: m, label: t(`method_${m}` as StringKey) }))} />
                  <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
                    <Switch value={call.readBackConfirmed} onValueChange={(v) => setCall({ ...call, readBackConfirmed: v })} accessibilityLabel={t('readBack')} />
                    <T>{t('readBack')}</T>
                  </View>
                  {logCall.error ? <ProblemView error={logCall.error} /> : null}
                  <Button icon="call-outline" title={t('logCall')} busy={logCall.isPending} disabled={!call.calledPersonName.trim() || !call.calledPersonRole.trim()}
                    onPress={() => logCall.mutate()} style={{ alignSelf: 'flex-start' }} />
                </View>
              ) : null}
            </Section>
          ) : null}

          {isClin ? (
            <Section title={t('acknowledge')}>
              <QueryView q={loop}>{(l) => (
                <View style={{ gap: space.xs }}>
                  <KeyValue k={t('orderingClinician')} v={l.orderingClinician} />
                  {l.activeCovers.length ? <KeyValue k={t('coveringClinicians')} v={l.activeCovers.map((c) => `${c.coverActor} (${c.kind})`).join(', ')} /> : null}
                  {l.actingAs ? <KeyValue k={t('actingAs')} v={l.actingAs} /> : null}
                  <KeyValue k={t('escalation')} v={`${t(`esc_${l.escalation.status}` as StringKey)}${l.escalation.dueAt ? ` ${formatDate(l.escalation.dueAt, lang, 'dateTime')}` : ''}`} last />
                  {o.status === 'completed' && !l.canAcknowledge && !l.acknowledgements.some((a) => a.acknowledgedBy === user?.subject) ? <T muted>{t('ackOnlyOrderer')}</T> : null}
                  <ResultAck order={o} canAck={l.canAcknowledge && canOpen(roles, 'resultAck')} onDone={refresh} />
                </View>
              )}</QueryView>
            </Section>
          ) : null}
        </Screen>
      )}</QueryView>
    </RequireScreen>
  );
}
