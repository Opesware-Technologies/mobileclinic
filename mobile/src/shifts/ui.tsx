/** "My shifts" building blocks: the today's-shift tile on every staff home, and the shift detail panel (phone page and iPad right column). */
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../AppProvider';
import { Avatar, Badge, Button, Card, Field, KeyValue, ProblemView, Row, Section, Skeleton, type Tone } from '../ui/components';
import { isUnavailable } from '../ui/patterns';
import { useSnackbar } from '../ui/Snackbar';
import { facilityLabel } from '../shell/api';
import { useFacilityNames } from '../shell/hooks';
import { shiftEndpoints, type MyShiftDetail, type ShiftStatus } from './api';
import { dateLabel, dayWindow, timeRange } from './logic';
import { useSt } from './strings';

export const STATUS_TONE: Record<ShiftStatus, Tone> = { scheduled: 'info', active: 'success', completed: 'neutral', absent: 'warning', reassigned: 'neutral' };

/** Flags are shown only when the server computed them (tenant grace configured): null = nothing shown. */
export function flagTexts(d: MyShiftDetail, s: ReturnType<typeof useSt>['s']): { text: string; tone: Tone }[] {
  const out: { text: string; tone: Tone }[] = [];
  if (d.flags.late === true) out.push({ text: s('late', { n: d.flags.lateMinutes ?? 0 }), tone: 'warning' });
  if (d.flags.late === false) out.push({ text: s('onTime'), tone: 'success' });
  if (d.flags.earlyLeave === true) out.push({ text: s('earlyLeave', { n: d.flags.earlyLeaveMinutes ?? 0 }), tone: 'warning' });
  return out;
}

/** Home tile: today's shift (start/end, ward, facility, role, colleagues). Hidden when the roster API is off for the tenant. */
export function TodayShiftTile() {
  const { api } = useApp();
  const { s, locale } = useSt();
  const names = useFacilityNames();
  const [w] = useState(() => dayWindow(new Date()));
  const q = useQuery({ queryKey: ['myShifts', 'today', w.from], queryFn: () => shiftEndpoints(api).today(w.from, w.to), retry: false });
  if (q.error && isUnavailable(q.error)) return null;
  if (q.error) return null;
  const d = q.data?.shift;
  return (
    <Section title={s('todayShift')} right={<Button compact kind="secondary" title={s('viewAll')} onPress={() => router.push('/(staff)/shifts')} />}>
      {q.isPending ? <Skeleton rows={1} /> : !d ? <Row last leading={<Avatar icon="calendar-outline" />} title={s('noShiftToday')} onPress={() => router.push('/(staff)/shifts')} /> : (
        <Row last leading={<Avatar icon="time-outline" tone="teal" />} title={`${timeRange(d.shift, locale)} · ${d.shift.assignedArea}`}
          subtitle={[d.shift.role, d.shift.facilityId ? facilityLabel(d.shift.facilityId, names.data, '') : null, d.colleagues.length ? `${s('colleagues')}: ${d.colleagues.join(', ')}` : null].filter(Boolean).join(' · ')}
          right={<Badge text={s(`st_${d.shift.status}`)} tone={STATUS_TONE[d.shift.status]} />} onPress={() => router.push(`/(staff)/shifts/${d.shift.id}`)} />
      )}
    </Section>
  );
}

/** Shift detail: times, ward, facility, role, colleagues (names only), clock in/out with device + server time, flags, swap / cover entry. */
export function ShiftDetailPanel({ id }: { id: string }) {
  const { api } = useApp();
  const { s, locale } = useSt();
  const snack = useSnackbar();
  const qc = useQueryClient();
  const names = useFacilityNames();
  const se = shiftEndpoints(api);
  const q = useQuery({ queryKey: ['myShifts', 'detail', id], queryFn: () => se.shift(id) });
  const done = (d: MyShiftDetail) => { qc.setQueryData(['myShifts', 'detail', id], d); qc.invalidateQueries({ queryKey: ['myShifts'] }); snack.show({ text: s('done'), tone: 'success' }); };
  const clockIn = useMutation({ mutationFn: () => se.clockIn(q.data!.shift), onSuccess: done });
  const clockOut = useMutation({ mutationFn: () => se.clockOut(q.data!.shift), onSuccess: done });
  if (q.isPending) return <Skeleton rows={4} />;
  if (q.error || !q.data) return <ProblemView error={q.error} onRetry={() => q.refetch()} />;
  const d = q.data;
  const t = (iso: string | null) => (iso ? new Date(iso).toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit' }) : '–');
  return (
    <>
      <Card title={`${dateLabel(d.shift.startTime, locale)} · ${timeRange(d.shift, locale)}`} right={<Badge text={s(`st_${d.shift.status}`)} tone={STATUS_TONE[d.shift.status]} />}>
        <KeyValue k={s('ward')} v={d.shift.assignedArea} />
        <KeyValue k={s('facility')} v={d.shift.facilityId ? facilityLabel(d.shift.facilityId, names.data, '') : '–'} />
        <KeyValue k={s('roleOnShift')} v={d.shift.role} last />
      </Card>
      <Section title={s('colleagues')}>
        {d.colleagues.length === 0 ? <Row last title={s('noColleagues')} /> : d.colleagues.map((n, i) => <Row key={n} last={i === d.colleagues.length - 1} leading={<Avatar name={n} />} title={n} />)}
      </Section>
      <Card>
        {!d.clockEnabled ? <KeyValue k={s('clockIn')} v={s('clockOff')} last /> : <>
          <KeyValue k={s('clockedIn')} v={d.attendance ? `${t(d.attendance.clockInServerAt)} (${s('serverTime')}) · ${t(d.attendance.clockInDeviceAt)} (${s('deviceTime')})` : '–'} />
          <KeyValue k={s('clockedOut')} v={d.attendance?.clockOutServerAt ? `${t(d.attendance.clockOutServerAt)} (${s('serverTime')}) · ${t(d.attendance.clockOutDeviceAt)} (${s('deviceTime')})` : '–'} last />
          {flagTexts(d, s).map((f) => <Badge key={f.text} text={f.text} tone={f.tone} />)}
          {d.canClockIn ? <Button title={s('clockIn')} icon="log-in-outline" haptic busy={clockIn.isPending} onPress={() => clockIn.mutate()} /> : null}
          {d.canClockOut ? <Button title={s('clockOut')} icon="log-out-outline" haptic busy={clockOut.isPending} onPress={() => clockOut.mutate()} /> : null}
          {clockIn.error || clockOut.error ? <ProblemView error={clockIn.error ?? clockOut.error} /> : null}
        </>}
      </Card>
      {d.shift.status === 'scheduled' && new Date(d.shift.startTime) > new Date() ? <SwapComposer id={d.shift.id} /> : null}
    </>
  );
}

function SwapComposer({ id }: { id: string }) {
  const { api } = useApp();
  const { s, locale } = useSt();
  const snack = useSnackbar();
  const qc = useQueryClient();
  const se = shiftEndpoints(api);
  const [open, setOpen] = useState(false);
  const [pick, setPick] = useState<{ userId: string; name: string; shiftId: string | null } | null>(null);
  const [reason, setReason] = useState('');
  const opts = useQuery({ queryKey: ['myShifts', 'swapOptions', id], queryFn: () => se.swapOptions(id), enabled: open });
  const send = useMutation({
    mutationFn: () => se.requestSwap(id, { kind: pick!.shiftId ? 'swap' : 'cover', targetUserId: pick!.userId, targetShiftId: pick!.shiftId, reason: reason.trim() || null }),
    onSuccess: () => { snack.show({ text: s('requestSent'), tone: 'success' }); setOpen(false); setPick(null); qc.invalidateQueries({ queryKey: ['shiftSwaps'] }); },
  });
  if (!open) return <Button kind="secondary" icon="swap-horizontal-outline" title={s('swapOrCover')} onPress={() => setOpen(true)} />;
  const cs = opts.data?.colleagues ?? [];
  return (
    <Section title={s('swapOrCover')}>
      {opts.isPending ? <Skeleton rows={2} /> : cs.length === 0 ? <Row last title={s('noColleaguesSameRole')} /> : cs.flatMap((c) => [
        <Row key={`${c.userId}-cover`} leading={<Avatar name={c.name} />} title={s('coverBy', { name: c.name })} subtitle={s('requestCover')}
          right={pick?.userId === c.userId && !pick.shiftId ? <Badge text="✓" tone="success" /> : undefined} onPress={() => setPick({ userId: c.userId, name: c.name, shiftId: null })} />,
        ...c.shifts.map((x) => (
          <Row key={x.id} leading={<Avatar icon="swap-horizontal-outline" />} title={s('swapWith', { name: c.name })} subtitle={`${dateLabel(x.startTime, locale)} · ${timeRange(x, locale)} · ${x.assignedArea}`}
            right={pick?.shiftId === x.id ? <Badge text="✓" tone="success" /> : undefined} onPress={() => setPick({ userId: c.userId, name: c.name, shiftId: x.id })} />
        )),
      ])}
      <Field label={s('reason')} value={reason} onChangeText={setReason} maxLength={500} />
      <Button title={s('send')} disabled={!pick} busy={send.isPending} onPress={() => send.mutate()} />
      {send.error ? <ProblemView error={send.error} /> : null}
    </Section>
  );
}
