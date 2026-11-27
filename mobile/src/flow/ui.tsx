/** Clinical flow UI: priority / wait chips, auto-refresh while focused, the triage next-step panel and the doctor's ready-for-consult list. */
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState, type ReactNode } from 'react';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { canOpen } from '../auth/roles';
import { useI18n } from '../i18n';
import type { QueueTicket } from '../api/types';
import { Avatar, Badge, Button, Card, Empty, ProblemView, QueryView, Row, Section, Segmented, T, Toast } from '../ui/components';
import { space } from '../ui/theme';
import { activeTicket, acuityByPatient, refetchEvery, refetchAll, formatAge, isTriagePoint, pointName, readyForConsult, routeTicket, sortQueue, splitPoints, type Priority, type ReadyRow } from './logic';
import { useFt } from './strings';

export { REFRESH_MS, refetchEvery } from './logic';

export function useFocused(): boolean {
  const [focused, setFocused] = useState(true);
  useFocusEffect(useCallback(() => { setFocused(true); return () => setFocused(false); }, []));
  return focused;
}

/** Priority chip: label + icon + tone (never colour alone). Routine shows a neutral chip so every row carries its priority. */
export function PriorityChip({ p }: { p: Priority }) {
  const { f } = useFt();
  return <Badge text={f(`p_${p}`)} tone={p === 'stat' ? 'danger' : p === 'urgent' ? 'warning' : p === 'untriaged' ? 'info' : 'neutral'} />;
}

/** Wait time, always shown; over the clinic's target it becomes a labelled warning chip. */
export function WaitChip({ minutes, breached }: { minutes: number | null | undefined; breached?: boolean }) {
  const { f } = useFt();
  if (minutes == null && !breached) return null;
  return breached ? <Badge text={`${f('overTarget')} · ${formatAge(minutes ?? 0)}`} tone="warning" /> : <Badge text={formatAge(minutes ?? 0)} />;
}

export const rowPriority = (p: Priority) => (p === 'stat' ? 'critical' as const : p === 'urgent' ? 'urgent' as const : undefined);

/** One ready-for-consult row: patient line, acuity chip, wait; tap opens the patient (banner, encounters, new encounter). */
export function ReadyRowView({ r, last }: { r: ReadyRow; last?: boolean }) {
  const { f } = useFt();
  return (
    <Row last={last} priority={rowPriority(r.priority)} leading={<Avatar name={r.patientName} />} title={r.patientName}
      subtitle={[r.room ? `${f('room')} ${r.room}` : null, r.waitedMinutes != null ? f('waited', { age: formatAge(r.waitedMinutes) }) : null].filter(Boolean).join(' · ')}
      right={<PriorityChip p={r.priority} />}
      accessibilityLabel={`${f(`p_${r.priority}`)}, ${r.patientName}${r.waitedMinutes != null ? `, ${f('waited', { age: formatAge(r.waitedMinutes) })}` : ''}`}
      onPress={r.patientId ? () => router.push({ pathname: '/(staff)/patient/[id]', params: { id: r.patientId! } }) : undefined} />
  );
}

/** All open doctor work items (every page). Its own cache key: the paged worklist screen keeps ['work', 'doctor']; invalidating ['work'] covers both. */
export const DOCTOR_ALL_KEY = ['work', 'doctor', 'all'] as const;
export function useDoctorWork(opts: { focused: boolean; enabled?: boolean; retry?: boolean }) {
  const { ep } = useApp();
  return useQuery({ queryKey: DOCTOR_ALL_KEY, queryFn: () => ep.workQueueAll('doctor'), refetchInterval: refetchEvery(opts.focused), enabled: opts.enabled ?? true, ...(opts.retry === false ? { retry: false } : {}) });
}

/** Visible warning when a list hit the paging cap (never silently truncated). */
export function TruncatedNote({ text }: { text: string }) {
  return <Toast text={text} tone="warning" />;
}

/** Data for the ready list: every open doctor work item + live tickets (for rooms). `refetch` reloads both (pull-to-refresh). */
export function useReady(room: string | null, opts: { focused: boolean }) {
  const { ep, user, facilityId } = useApp();
  const roles = user?.roles ?? [];
  const every = refetchEvery(opts.focused);
  const work = useDoctorWork({ focused: opts.focused });
  const ticketsOn = canOpen(roles, 'queue');
  const tickets = useQuery({ queryKey: ['tickets', 'waiting', facilityId], queryFn: () => ep.tickets({ status: 'waiting', facilityId: facilityId ?? undefined }), enabled: ticketsOn, refetchInterval: every });
  const rows = work.data ? readyForConsult(work.data.items, tickets.data?.items, room) : undefined;
  const refetch = () => refetchAll([work, ticketsOn && tickets]);
  return { work, tickets, rows, truncated: !!work.data?.truncated, refetch, isRefetching: work.isRefetching || (ticketsOn && tickets.isRefetching) };
}
export type ReadyData = Pick<ReturnType<typeof useReady>, 'work' | 'rows' | 'truncated'>;

/** The ready list for data loaded by the screen (so the screen's pull-to-refresh drives the same queries). */
export function ReadyListView({ data, limit }: { data: ReadyData; limit?: number }): ReactNode {
  const { f } = useFt();
  const { work, rows, truncated } = data;
  const shown = rows && limit ? rows.slice(0, limit) : rows;
  return (
    <Section title={f('readyTitle')}>
      {truncated ? <TruncatedNote text={f('readyTruncated')} /> : null}
      <QueryView q={work}>{() => !shown?.length ? <Empty text={f('readyEmpty')} icon="checkmark-done-outline" /> : <>
        {shown.map((r, i) => <ReadyRowView key={r.id} r={r} last={i === shown.length - 1 && !(limit && rows!.length > limit)} />)}
        {limit && rows!.length > limit ? <Row last title={f('seeAll', { n: `${rows!.length}${truncated ? '+' : ''}` })} onPress={() => router.push('/(staff)/ready')} /> : null}
      </>}</QueryView>
    </Section>
  );
}

/** Doctor's list, self-loading (home preview with `limit`). */
export function ReadyList({ limit, room }: { limit?: number; room?: string | null }) {
  const focused = useFocused();
  return <ReadyListView data={useReady(room ?? null, { focused })} limit={limit} />;
}

/**
 * After a pre-consult is saved: send to doctor (consultation room), send to another service point, or keep in queue.
 * Uses the patient-queue ticket transitions (call -> serve -> route + servicePointCode, If-Match each step).
 */
export function NextStep({ patientId, ticketId }: { patientId: string; ticketId?: string | null }) {
  const { f, lang } = useFt();
  const { t } = useI18n();
  const { ep, facilityId } = useApp();
  const qc = useQueryClient();
  const [mode, setMode] = useState<'doctor' | 'other'>('doctor');
  const [done, setDone] = useState<string | null>(null);
  const tickets = useQuery({ queryKey: ['tickets', 'patient', patientId], queryFn: () => ep.tickets({ patientId, facilityId: facilityId ?? undefined }), retry: false });
  const points = useQuery({ queryKey: ['servicePoints'], queryFn: () => ep.servicePoints(), retry: false, staleTime: 5 * 60_000 });
  const ticket: QueueTicket | null = (ticketId ? tickets.data?.items.find((t) => t.id === ticketId) : null) ?? activeTicket(tickets.data?.items);
  const { consult, other } = splitPoints(points.data, ticket?.servicePointCode);
  const go = useMutation({
    mutationFn: (code: string) => routeTicket(ticket!, code, ep.transitionTicket),
    onSuccess: (_t, code) => {
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
      const p = (points.data ?? []).find((x) => x.code === code);
      setDone(f('routedTo', { point: p ? pointName(p, lang) : code }));
      qc.invalidateQueries({ queryKey: ['tickets'] }); qc.invalidateQueries({ queryKey: ['work'] });
    },
  });

  if (done) return <><Toast text={done} tone="success" /><Button title={t('queueTitle')} kind="secondary" onPress={() => router.back()} /></>;
  const list = mode === 'doctor' ? consult : other;
  return (
    <Card title={f('nextStep')}>
      <T variant="secondary" muted style={{ marginBottom: space.m }}>{f('nextStepHint')}</T>
      {tickets.isPending || points.isPending ? null : !ticket ? <T variant="secondary">{f('noTicket')}</T> : (
        <>
          <Segmented label={f('nextStep')} value={mode} onChange={setMode} options={[{ value: 'doctor', label: f('sendToDoctor') }, { value: 'other', label: f('sendElsewhere') }]} />
          <T variant="small" muted style={{ marginVertical: space.s }}>{mode === 'doctor' ? `${f('sendToDoctorHint')} ${f('doctorAssignNote')}` : f('servicePoint')}</T>
          {points.error ? <ProblemView error={points.error} onRetry={() => points.refetch()} /> : null}
          {list.length === 0 && !points.error ? <T variant="secondary">{mode === 'doctor' ? f('noRooms') : f('readyEmpty')}</T> : null}
          <View style={{ gap: space.s }}>
            {list.map((p) => (
              <Button key={p.code} kind={mode === 'doctor' ? 'primary' : 'secondary'} icon={mode === 'doctor' ? 'medkit-outline' : 'arrow-forward-outline'}
                title={`${mode === 'doctor' ? f('sendToDoctor') : f('sendElsewhere')}: ${pointName(p, lang)}`}
                accessibilityLabel={`${mode === 'doctor' ? f('sendToDoctor') : f('sendElsewhere')}: ${pointName(p, lang)}`}
                busy={go.isPending && go.variables === p.code} disabled={go.isPending} onPress={() => go.mutate(p.code)} />
            ))}
          </View>
          {go.error ? <ProblemView error={go.error} onRetry={() => tickets.refetch()} /> : null}
        </>
      )}
      <View style={{ marginTop: space.m }}><Button kind="secondary" icon="list-outline" title={f('keepInQueue')} onPress={() => router.back()} /></View>
    </Card>
  );
}

/** Triage nurse home: the waiting tickets at the triage point (all points when none is named triage), acuity then arrival. */
export function QueuePreview({ limit }: { limit: number }) {
  const { f } = useFt();
  const { ep, user, facilityId } = useApp();
  const focused = useFocused();
  const every = refetchEvery(focused);
  const points = useQuery({ queryKey: ['servicePoints'], queryFn: () => ep.servicePoints(), retry: false, staleTime: 5 * 60_000 });
  const sp = (points.data ?? []).find((p) => p.active !== false && isTriagePoint(p))?.code ?? '';
  const q = useQuery({ queryKey: ['tickets', 'waiting', facilityId, sp], queryFn: () => ep.tickets({ status: 'waiting', facilityId: facilityId ?? undefined, servicePointCode: sp || undefined }), refetchInterval: every, enabled: !points.isPending });
  const doctor = useDoctorWork({ focused, enabled: canOpen(user?.roles ?? [], 'worklist'), retry: false });
  const rows = q.data ? sortQueue(q.data.items, acuityByPatient(doctor.data?.items)) : [];
  const shown = rows.slice(0, limit);
  return (
    <Section title={f('waitingTriage')}>
      {doctor.data?.truncated ? <TruncatedNote text={f('acuityTruncated')} /> : null}
      <QueryView q={q}>{() => !shown.length ? <Empty text={f('readyEmpty')} icon="checkmark-done-outline" /> : <>
        {shown.map((r, i) => { const name = r.patientName ?? r.ticket.token ?? ''; return (
          <Row key={r.ticket.id} last={i === shown.length - 1 && rows.length <= limit} priority={rowPriority(r.priority)} leading={<Avatar name={name} />} title={name}
            subtitle={[r.ticket.token, r.waitMinutes != null ? f('waited', { age: formatAge(r.waitMinutes) }) : null, r.breached ? f('overTarget') : null].filter(Boolean).join(' · ')}
            right={<PriorityChip p={r.priority} />}
            onPress={r.ticket.patientId && canOpen(user?.roles ?? [], 'triage')
              ? () => router.push({ pathname: '/(staff)/triage', params: { patientId: r.ticket.patientId!, ticketId: r.ticket.id, label: `${r.ticket.token ?? ''} ${r.patientName ?? ''}`.trim() } })
              : () => router.push('/(staff)/queue')} />
        ); })}
        {rows.length > limit ? <Row last title={f('seeAll', { n: String(rows.length) })} onPress={() => router.push('/(staff)/queue')} /> : null}
      </>}</QueryView>
    </Section>
  );
}
