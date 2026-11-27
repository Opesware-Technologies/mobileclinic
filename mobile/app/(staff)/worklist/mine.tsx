/**
 * "My worklist": the caller's own items (results and Health Chat items they acknowledged, assigned tasks). Segments To do / In progress / Done, filters by
 * type and priority, paginated Done history, row actions Start / Mark done (offline-capable, kind worklist_complete) / Open in Health Chat / Open record.
 * The server only returns the caller's items; opening a source re-checks access at the source.
 */
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useMemo, useState } from 'react';
import { View } from 'react-native';
import { useApp, useQueueState } from '../../../src/AppProvider';
import { newIdempotencyKey } from '../../../src/api/client';
import { ApiProblem } from '../../../src/api/problem';
import { WORKLIST_ROLES, worklistApi, worklistPaths, type WorklistItem, type WorklistPriority, type WorklistSourceType } from '../../../src/api/worklist';
import { submitOrQueue } from '../../../src/offline/submit';
import { Badge, Button, Card, Empty, Field, ProblemView, Screen, Segmented, Skeleton, T, Toast } from '../../../src/ui/components';
import { formatDate } from '../../../src/ui/format';
import { space } from '../../../src/ui/theme';
import { orderItems, pendingCompletions, SEGMENTS, statusesFor, visible, type Segment } from '../../../src/worklist/logic';
import { useWl, type WlKey } from '../../../src/worklist/strings';

type TypeFilter = 'all' | WorklistSourceType;
type PrioFilter = 'all' | WorklistPriority;
const TYPES: TypeFilter[] = ['all', 'lab_result', 'imaging_result', 'prescription', 'handover_item'];
const PRIOS: PrioFilter[] = ['all', 'critical', 'high', 'routine'];

export default function MyWorklist() {
  const { user, api, online, queue } = useApp();
  const { lang, wt } = useWl();
  const qc = useQueryClient();
  const wl = useMemo(() => worklistApi(api), [api]);
  const queued = useQueueState();
  const pending = useMemo(() => pendingCompletions(queued), [queued]);
  const [seg, setSeg] = useState<Segment>('todo');
  const [type, setType] = useState<TypeFilter>('all');
  const [prio, setPrio] = useState<PrioFilter>('all');
  const [completing, setCompleting] = useState<string | null>(null);
  const [note, setNote] = useState('');
  const [toast, setToast] = useState<string | null>(null);
  const [err, setErr] = useState<unknown>(null);
  const allowed = (user?.roles ?? []).some((r) => WORKLIST_ROLES.includes(r));

  const q = useInfiniteQuery({
    queryKey: ['worklist', 'mine', seg, type, prio],
    queryFn: ({ pageParam }) => wl.mine({ status: statusesFor(seg), type: type === 'all' ? undefined : type, priority: prio === 'all' ? undefined : prio, cursor: pageParam ?? undefined }),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => last.nextCursor,
    enabled: allowed,
    retry: false,
  });
  const refresh = () => qc.invalidateQueries({ queryKey: ['worklist'] });
  const start = useMutation({ mutationFn: (i: WorklistItem) => wl.start(i.id, i.version), onSuccess: () => { setToast(wt('started')); refresh(); }, onError: setErr });

  if (!allowed) return <Screen title={wt('title')}><ProblemView error={new ApiProblem(403, { status: 403, title: 'Forbidden' })} /></Screen>;

  const complete = async (i: WorklistItem) => {
    setErr(null);
    try {
      const out = await submitOrQueue({
        online, queue, kind: 'worklist_complete', path: worklistPaths.complete(i.id), body: { note: note.trim() || null }, idempotencyKey: newIdempotencyKey(),
        label: wt('title'), refId: i.id, ifMatch: i.version,
        send: (p, b, k, extra) => api.post(p, b, { idempotencyKey: k, ifMatch: extra?.ifMatch ?? i.version }),
      });
      setToast(out.kind === 'queued' ? wt('queued') : wt('completed'));
      setCompleting(null); setNote('');
      refresh();
    } catch (e) { setErr(e); }
  };

  const statuses = statusesFor(seg);
  const raw = (q.data?.pages ?? []).flatMap((p) => p.items).filter((i) => statuses.includes(i.status));
  const items = orderItems(visible(raw, seg, pending), seg);
  const typeLabel = (t: WorklistSourceType | null) => wt(`type_${t ?? 'none'}` as WlKey);

  return (
    <Screen title={wt('title')} onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
      <Segmented label={wt('segments')} value={seg} onChange={setSeg} options={SEGMENTS.map((s) => ({ value: s, label: wt(`seg_${s}` as WlKey) }))} />
      <T muted>{wt('filters')}</T>
      <Segmented label={wt('filterType')} value={type} onChange={setType} options={TYPES.map((t) => ({ value: t, label: t === 'all' ? wt('all') : typeLabel(t) }))} />
      <Segmented label={wt('filterPriority')} value={prio} onChange={setPrio} options={PRIOS.map((p) => ({ value: p, label: p === 'all' ? wt('all') : wt(`prio_${p}` as WlKey) }))} />
      {toast ? <Toast text={toast} /> : null}
      {err ? <ProblemView error={err} /> : null}
      {q.isPending ? <Skeleton /> : q.error && !q.data ? <ProblemView error={q.error} onRetry={() => q.refetch()} /> : items.length === 0
        ? <Empty text={wt(`empty_${seg}` as WlKey)} icon="checkmark-done-outline" />
        : items.map((i) => {
          const summary = lang === 'fr' ? i.summaryFr : i.summaryEn;
          const when = i.status === 'DONE' && i.completedAt ? wt('completedAt', { time: formatDate(i.completedAt, lang, 'relative') })
            : i.acknowledgedAt ? wt('acknowledgedAt', { time: formatDate(i.acknowledgedAt, lang, 'relative') }) : formatDate(i.createdAt, lang, 'relative');
          return (
            <Card key={i.id}>
              <View style={{ gap: space.xs }} accessible accessibilityLabel={`${summary}, ${wt(`prio_${i.priority}` as WlKey)}, ${typeLabel(i.sourceType)}, ${when}`}>
                <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.xs }}>
                  <Badge text={wt(`prio_${i.priority}` as WlKey)} tone={i.priority === 'critical' ? 'danger' : i.priority === 'high' ? 'warning' : 'neutral'} />
                  <Badge text={typeLabel(i.sourceType)} tone="info" />
                  <Badge text={wt(`origin_${i.origin}` as WlKey)} tone="neutral" />
                </View>
                <T>{summary}</T>
                <T muted>{when}</T>
                {i.completionNote ? <T muted>{i.completionNote}</T> : null}
              </View>
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.s }}>
                {i.status === 'TODO' ? <Button compact kind="secondary" icon="play-outline" title={wt('start')} busy={start.isPending && start.variables?.id === i.id} disabled={!online} onPress={() => start.mutate(i)} /> : null}
                {i.status === 'TODO' || i.status === 'IN_PROGRESS'
                  ? <Button compact icon="checkmark-outline" title={wt('complete')} onPress={() => { setCompleting(completing === i.id ? null : i.id); setNote(''); }} /> : null}
                {i.conversationId ? <Button compact kind="tertiary" icon="chatbubbles-outline" title={wt('openChat')} onPress={() => router.push(`/(staff)/conversation/${i.conversationId}`)} /> : null}
                <Button compact kind="tertiary" icon="person-outline" title={wt('openRecord')} onPress={() => router.push(`/(staff)/patient/${i.patientId}`)} />
              </View>
              {completing === i.id ? (
                <View style={{ gap: space.s, marginTop: space.s }}>
                  <T>{wt('completeConfirm')}</T>
                  <Field label={wt('completeNote')} value={note} onChangeText={setNote} maxLength={1000} multiline />
                  <View style={{ flexDirection: 'row', gap: space.s }}>
                    <Button compact title={wt('done')} onPress={() => complete(i)} />
                    <Button compact kind="secondary" title={wt('cancel')} onPress={() => setCompleting(null)} />
                  </View>
                </View>
              ) : null}
            </Card>
          );
        })}
      {q.hasNextPage ? <Button kind="secondary" title={wt('loadMore')} busy={q.isFetchingNextPage} onPress={() => q.fetchNextPage()} /> : null}
    </Screen>
  );
}
