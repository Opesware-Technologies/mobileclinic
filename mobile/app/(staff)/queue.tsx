import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { router } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { canOpen } from '../../src/auth/roles';
import type { QueueTicket, TicketAction } from '../../src/api/types';
import { acuityByPatient, isTriagePoint, pointName, sortQueue } from '../../src/flow/logic';
import { useFt } from '../../src/flow/strings';
import { PriorityChip, refetchEvery, rowPriority, TruncatedNote, useDoctorWork, useFocused, WaitChip } from '../../src/flow/ui';
import { useI18n } from '../../src/i18n';
import { Avatar, Button, Empty, ProblemView, QueryView, Row, Screen, Section, Segmented, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { SyncBanner } from '../../src/ui/SyncBanner';
import { colors, space } from '../../src/ui/theme';

/**
 * Patient queue: acuity first (STAT, urgent, not yet triaged, routine), then arrival; refreshes every 30 s while focused and on pull.
 * Acuity comes from the open doctor work items the server creates when a pre-consult is saved; a patient without one is "not yet triaged".
 */
export default function Queue() {
  const { t } = useI18n();
  const { f, lang } = useFt();
  const { ep, user, facilityId } = useApp();
  const qc = useQueryClient();
  const focused = useFocused();
  const every = refetchEvery(focused);
  const roles = user?.roles ?? [];
  const [status, setStatus] = useState<'waiting' | 'called' | 'served'>('waiting');
  const [point, setPoint] = useState<string | null>(null);   // null = not chosen yet (defaults to the triage point when there is one)
  const points = useQuery({ queryKey: ['servicePoints'], queryFn: () => ep.servicePoints(), retry: false, staleTime: 5 * 60_000 });
  const triagePoint = (points.data ?? []).find((p) => p.active !== false && isTriagePoint(p))?.code ?? '';
  const sp = point ?? triagePoint;
  const q = useQuery({ queryKey: ['tickets', status, facilityId, sp], queryFn: () => ep.tickets({ status, facilityId: facilityId ?? undefined, servicePointCode: sp || undefined }), refetchInterval: every });
  const doctorOn = canOpen(roles, 'worklist');
  const doctor = useDoctorWork({ focused, enabled: doctorOn, retry: false });
  const acuity = acuityByPatient(doctor.data?.items);
  const move = useMutation({
    mutationFn: ({ tk, action }: { tk: QueueTicket; action: TicketAction }) => ep.transitionTicket(tk.id, action, tk.version ?? 0),
    onSuccess: () => { Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined); qc.invalidateQueries({ queryKey: ['tickets'] }); },
  });
  const canTriage = canOpen(roles, 'triage');
  const shownPoints = (points.data ?? []).filter((p) => p.active !== false).slice(0, 3);
  const updated = q.dataUpdatedAt ? new Date(q.dataUpdatedAt).toLocaleTimeString(lang === 'fr' ? 'fr-FR' : 'en-GB', { hour: '2-digit', minute: '2-digit' }) : '';

  return (
    <RequireScreen id="queue">
      <Screen onRefresh={() => { q.refetch(); if (doctorOn) doctor.refetch(); }} refreshing={q.isRefetching}>
        <SyncBanner />
        <Segmented label={t('status')} value={status} onChange={setStatus}
          options={[{ value: 'waiting', label: t('waiting') }, { value: 'called', label: t('called') }, { value: 'served', label: t('serving') }]} />
        {shownPoints.length ? <Segmented label={f('servicePoint')} value={sp} onChange={(v) => setPoint(v)}
          options={[{ value: '', label: f('allPoints') }, ...shownPoints.map((p) => ({ value: p.code, label: pointName(p, lang) }))]} /> : null}
        <T variant="small" muted accessibilityLiveRegion="polite">{f('autoRefresh')}{updated ? ` · ${f('updatedAt', { time: updated })}` : ''}</T>
        {doctor.data?.truncated ? <TruncatedNote text={f('acuityTruncated')} /> : null}
        {move.error ? <ProblemView error={move.error} onRetry={() => q.refetch()} /> : null}
        <Section>
          <QueryView q={q}>{(d) => { const rows = sortQueue(d.items, acuity); return rows.length === 0 ? <Empty text={t('noResults')} icon="people-outline" /> : <>{rows.map((r, i) => { const tk = r.ticket; const name = r.patientName ?? tk.token ?? ''; return (
            <View key={tk.id} style={{ borderBottomWidth: i === rows.length - 1 ? 0 : 1, borderBottomColor: colors.hairline, paddingBottom: space.m }}>
              <Row last priority={rowPriority(r.priority)} leading={<Avatar name={name} />} title={name}
                subtitle={[tk.token, tk.servicePointCode].filter(Boolean).join(' · ')}
                right={<View style={{ gap: space.xs, alignItems: 'flex-end' }}><PriorityChip p={r.priority} /><WaitChip minutes={r.waitMinutes} breached={r.breached} /></View>}
                accessibilityLabel={`${f(`p_${r.priority}`)}, ${name}, ${tk.token ?? ''}${r.breached ? `, ${f('overTarget')}` : ''}${r.waitMinutes != null ? `, ${r.waitMinutes} min` : ''}`} />
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, paddingLeft: '13%' }}>
                {status === 'waiting' ? <Button compact kind="secondary" title={t('call')} onPress={() => move.mutate({ tk, action: 'call' })} busy={move.isPending && move.variables?.tk.id === tk.id} /> : null}
                {status === 'called' ? <Button compact kind="secondary" title={t('serve')} onPress={() => move.mutate({ tk, action: 'serve' })} /> : null}
                {canTriage && tk.patientId ? <Button compact kind="secondary" icon="pulse-outline" title={t('vitals')} onPress={() => router.push({ pathname: '/(staff)/triage', params: { patientId: tk.patientId!, ticketId: tk.id, label: `${tk.token ?? ''} ${r.patientName ?? ''}`.trim() } })} /> : null}
              </View>
            </View>
          ); })}</>; }}</QueryView>
        </Section>
      </Screen>
    </RequireScreen>
  );
}
