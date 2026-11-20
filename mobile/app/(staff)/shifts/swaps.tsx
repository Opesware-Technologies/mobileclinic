import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Stack } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Badge, Button, Card, Empty, Field, KeyValue, QueryView, Screen, Section, TabStrip } from '../../../src/ui/components';
import { shiftEndpoints, type ShiftSwap, type SwapAction } from '../../../src/shifts/api';
import { dateLabel } from '../../../src/shifts/logic';
import { useSt } from '../../../src/shifts/strings';

type Box = 'mine' | 'incoming' | 'approvals';

/** Swap / cover requests: mine (cancel), for me (accept / decline), to approve (admin, hr_payroll: approve / reject with a note; never a party). */
export default function Swaps() {
  const { api, user } = useApp();
  const { s } = useSt();
  const approver = (user?.roles ?? []).some((r) => r === 'admin' || r === 'hr_payroll');
  const [box, setBox] = useState<Box>('incoming');
  const q = useQuery({ queryKey: ['shiftSwaps', box], queryFn: () => shiftEndpoints(api).swaps(box) });
  const opts = [{ value: 'incoming' as Box, label: s('incoming') }, { value: 'mine' as Box, label: s('mine') }, ...(approver ? [{ value: 'approvals' as Box, label: s('approvals') }] : [])];
  return (
    <>
      <Stack.Screen options={{ title: s('swaps') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <TabStrip label={s('swaps')} value={box} onChange={setBox} options={opts} />
        <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={s('noSwaps')} icon="swap-horizontal-outline" /> : <>{d.items.map((r) => <SwapCard key={r.id} r={r} box={box} />)}</>}</QueryView>
      </Screen>
    </>
  );
}

function SwapCard({ r, box }: { r: ShiftSwap; box: Box }) {
  const { api } = useApp();
  const { s, locale } = useSt();
  const qc = useQueryClient();
  const [note, setNote] = useState('');
  const act = useMutation({ mutationFn: (a: SwapAction) => shiftEndpoints(api).swapAction(r, a, note.trim() || undefined), onSuccess: () => { qc.invalidateQueries({ queryKey: ['shiftSwaps'] }); qc.invalidateQueries({ queryKey: ['myShifts'] }); } });
  const tone = r.status === 'approved' ? 'success' : r.status.startsWith('pending') ? 'warning' : 'neutral';
  return (
    <Card title={`${s(`kind_${r.kind}`)} · ${r.requesterName} → ${r.targetUserName}`} right={<Badge text={s(`sw_${r.status}`)} tone={tone} />}>
      <KeyValue k={s('reason')} v={r.reason ?? '–'} />
      <KeyValue k={s('note')} v={r.decisionNote ?? '–'} />
      <KeyValue k="" v={dateLabel(r.createdAt, locale)} last />
      {box === 'incoming' && r.status === 'pending_colleague' ? <Section>
        <Button title={s('accept')} busy={act.isPending} onPress={() => act.mutate('acceptance')} />
        <Button kind="secondary" title={s('decline')} onPress={() => act.mutate('declination')} />
      </Section> : null}
      {box === 'mine' && r.status.startsWith('pending') ? <Button kind="secondary" title={s('cancelRequest')} busy={act.isPending} onPress={() => act.mutate('cancellation')} /> : null}
      {box === 'approvals' && r.status === 'pending_approval' ? <Section>
        <Field label={s('note')} value={note} onChangeText={setNote} maxLength={500} hint={s('noteRequired')} />
        <Button title={s('approve')} busy={act.isPending} onPress={() => act.mutate('approval')} />
        <Button kind="danger" title={s('reject')} disabled={!note.trim()} onPress={() => act.mutate('rejection')} />
      </Section> : null}
      {act.error ? <Empty text={String((act.error as Error).message)} icon="alert-circle-outline" /> : null}
    </Card>
  );
}
