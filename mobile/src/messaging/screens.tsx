/**
 * Staff secure messaging screens: conversation list (with iPad split view), conversation (pinned patient banner, polling with ETag, composer with
 * offline queue), new conversation / group / care team / consult with the facility-scoped directory, and the quoted-item detail.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import * as ScreenCapture from 'expo-screen-capture';
import { useEffect, useMemo, useRef, useState } from 'react';
import { ActionSheetIOS, Alert, Platform, ScrollView, View } from 'react-native';
import { useApp } from '../AppProvider';
import { newIdempotencyKey } from '../api/client';
import { ApiProblem } from '../api/problem';
import { submitOrQueue } from '../offline/submit';
import { Avatar, Badge, Button, Card, Empty, Field, ProblemView, QueryView, Row, Screen, Section, Segmented, Skeleton, T, Toast, useWide } from '../ui/components';
import { formatDate } from '../ui/format';
import { bannerFrom, PatientBanner } from '../ui/PatientBanner';
import { colors, space } from '../ui/theme';
import { messagingApi, messagingPaths, type AttachmentView, type ChatMessage, type ConversationKind, type ConversationSummary, type StaffEntry } from './api';
import { awaitingMyAck, breakGlassPurposeOk, effectivePriority, isSharedMessage, mergeMessages, pollMs, purposeListFor, requiresAck } from './logic';
import { holdChatCaptureLock } from './privacy';
import { itemLabel, useMt, type MsgKey } from './strings';
import { ChatFrame } from './chatLayout';
import { chatOutbox, useChatFiles } from './chatFiles';
import { ImageViewer, openDocument, shareOutside } from './attachmentsUi';
import { Composer, MessageBubble, OrdersNotice, OpenedItemView, PickList, PickerShell, PriorityBadge, type ComposerOutput, type PickedItem } from './ui';

export function useMessaging() {
  const { api } = useApp();
  return useMemo(() => messagingApi(api), [api]);
}

/** Health Chat capture lock on top of S-04 (see ./privacy). */
export function useChatCaptureLock() {
  useEffect(() => holdChatCaptureLock(ScreenCapture), []);
}

/** Maps a resolution failure to a message: 409 already resolved, 404 nothing recorded for this message (or server without the log). */
export function resolutionNote(e: unknown): MsgKey | null {
  if (e instanceof ApiProblem && e.status === 409) return 'purposeAlready';
  if (e instanceof ApiProblem && e.status === 404) return 'purposeNothing';
  return null;
}

const KIND_ICON: Record<ConversationKind, 'person-outline' | 'people-outline' | 'medkit-outline' | 'business-outline' | 'help-buoy-outline'> = {
  direct: 'person-outline', group: 'people-outline', care_team: 'medkit-outline', department: 'business-outline', consult: 'help-buoy-outline',
};

// ---- list ----
export function MessagesHome() {
  const { lang, mt } = useMt();
  const m = useMessaging();
  const wide = useWide();
  const [sel, setSel] = useState<string | null>(null);
  useChatCaptureLock();
  const q = useQuery({ queryKey: ['messaging', 'conversations'], queryFn: m.conversations, refetchInterval: pollMs(false, false), retry: false });
  const open = (c: ConversationSummary) => (wide ? setSel(c.id) : router.push(`/(staff)/conversation/${c.id}`));
  const list = (
    <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={mt('noConversations')} icon="chatbubbles-outline" /> : <Section>{d.items.map((c, i) => (
      <Row key={c.id} last={i === d.items.length - 1} leading={<Avatar icon={KIND_ICON[c.kind]} />}
        priority={c.unreadUrgent > 0 ? (c.lastPriority === 'stat' ? 'critical' : 'urgent') : undefined}
        title={c.title}
        subtitle={`${mt(`kind_${c.kind}` as MsgKey)}${c.lastSenderName ? ` · ${c.lastSenderName}` : ''} · ${formatDate(c.lastMessageAt, lang, 'relative')}${c.muted ? ` · ${mt('muted')}` : ''}`}
        right={c.unread ? <Badge text={String(c.unread)} tone={c.unreadUrgent ? 'danger' : 'info'} /> : undefined}
        accessibilityLabel={`${c.title}${c.unread ? `, ${c.unread} ${mt('unread')}` : ''}`}
        onPress={() => open(c)} />
    ))}</Section>}</QueryView>
  );
  const actions = (
    <View style={{ flexDirection: 'row', gap: space.s, flexWrap: 'wrap' }}>
      <Button title={mt('newConversation')} icon="create-outline" onPress={() => router.push('/(staff)/conversation/new')} compact />
      <Button title={mt('newGroup')} icon="people-outline" kind="secondary" onPress={() => router.push({ pathname: '/(staff)/conversation/new', params: { kind: 'group' } })} compact />
    </View>
  );
  if (!wide) return <Screen title={mt('messages')} onRefresh={() => q.refetch()} refreshing={q.isRefetching}>{actions}{list}</Screen>;
  return (
    <View style={{ flex: 1, flexDirection: 'row', backgroundColor: colors.bg }}>
      <View style={{ width: 380, borderRightWidth: 1, borderRightColor: colors.hairline }}>
        <Screen title={mt('messages')} onRefresh={() => q.refetch()} refreshing={q.isRefetching}>{actions}{list}</Screen>
      </View>
      <View style={{ flex: 1 }}>{sel ? <ConversationScreen id={sel} /> : <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}><T muted>{mt('selectConversation')}</T></View>}</View>
    </View>
  );
}

// ---- conversation ----
export function ConversationScreen({ id }: { id: string }) {
  const { mt } = useMt();
  const m = useMessaging();
  const { user, online, queue, api } = useApp();
  const qc = useQueryClient();
  useChatCaptureLock();
  const conv = useQuery({ queryKey: ['messaging', 'conversation', id], queryFn: () => m.conversation(id), retry: false });
  const purposes = useQuery({ queryKey: ['messaging', 'purposes'], queryFn: m.purposes, retry: false, staleTime: 10 * 60_000 });
  // 404 -> built-in list (api helper); network error / 5xx -> last fetched list, else an error state that blocks a required purpose
  const pl = purposeListFor(purposes);
  const [older, setOlder] = useState<ChatMessage[]>([]);
  const msgs = useQuery({ queryKey: ['messaging', 'messages', id], queryFn: () => m.messages(id), retry: false,
    refetchInterval: (query) => pollMs(true, (query.state.data?.items ?? []).some(awaitingMyAck)) });
  const all = mergeMessages(older, msgs.data?.items ?? []);
  useEffect(() => { if (msgs.data?.newestSeq) m.markRead(id).then(() => qc.invalidateQueries({ queryKey: ['messaging', 'conversations'] })).catch(() => undefined); }, [msgs.data?.newestSeq]); // eslint-disable-line react-hooks/exhaustive-deps
  const banner = useQuery({ queryKey: ['banner', conv.data?.patientId], queryFn: () => fetchBanner(api, conv.data!.patientId!), enabled: !!conv.data?.patientId, retry: false });
  const [note, setNote] = useState<string | null>(null);
  const refresh = () => { qc.invalidateQueries({ queryKey: ['messaging', 'messages', id] }); qc.invalidateQueries({ queryKey: ['messaging', 'conversations'] }); };
  const ack = useMutation({ mutationFn: (mid: string) => m.acknowledge(mid), onSuccess: refresh });
  const chart = useMutation({ mutationFn: (mid: string) => m.saveToChart(mid, newIdempotencyKey()), onSuccess: () => { setNote(mt('savedToChart')); refresh(); } });
  const hide = useMutation({ mutationFn: (mid: string) => m.hide(mid), onSuccess: refresh });
  const resolve = useMutation({
    mutationFn: (x: { mid: string; status: 'resolved' | 'not_needed' }) => m.resolveDisclosure(x.mid, x.status),
    onSuccess: (_d, x) => setNote(mt(x.status === 'resolved' ? 'purposeResolvedDone' : 'purposeNotNeededDone')),
    onError: (e) => { const k = resolutionNote(e); if (k) setNote(mt(k)); },
  });
  const mute = useMutation({ mutationFn: (v: boolean) => m.mute(id, v), onSuccess: () => qc.invalidateQueries({ queryKey: ['messaging'] }) });
  const [busy, setBusy] = useState(false);
  const list = useRef<{ scrollToEnd: (o?: { animated?: boolean }) => void } | null>(null);
  const lastNewest = useRef<string | null>(null);
  const [err, setErr] = useState<unknown>(null);
  const canChart = (user?.roles ?? []).includes('clinician') && !!conv.data?.patientId;
  const files = useChatFiles(id, () => refresh());
  const [viewing, setViewing] = useState<AttachmentView | null>(null);
  const askHide = (mid: string) => {
    const go = () => hide.mutate(mid);
    if (Platform.OS === 'ios') ActionSheetIOS.showActionSheetWithOptions({ options: [mt('deleteForMe'), mt('close')], destructiveButtonIndex: 0, cancelButtonIndex: 1, message: mt('deleteForMeHint') }, (i) => { if (i === 0) go(); });
    else Alert.alert(mt('deleteForMe'), mt('deleteForMeHint'), [{ text: mt('close'), style: 'cancel' }, { text: mt('deleteForMe'), style: 'destructive', onPress: go }]);
  };
  const send = async (x: ComposerOutput) => {
    setBusy(true); setErr(null);
    try {
      const base = { body: x.text || null, priority: effectivePriority(x.priority, x.template, x.fields), template: x.template, fields: x.template ? x.fields : null, items: x.items.map(({ type, id: iid }) => ({ type, id: iid })),
        ...(x.purposeCode ? { purposeCode: x.purposeCode, purposeText: x.purposeText } : {}) };
      const ready = x.files.every((f) => f.status === 'done' && f.attachmentId);
      if (x.files.length && !ready) {
        // offline (or a file not uploaded yet): the message waits in the file outbox and goes out on reconnect
        await chatOutbox().add({ id: newIdempotencyKey(), conversationId: id, createdAt: Date.now(), message: base, messageKey: newIdempotencyKey(), files: x.files.map((f) => ({ ...f, status: f.status === 'done' ? 'done' : 'waiting' })) });
        files.clear(); setNote(mt('filesQueued'));
        return true;
      }
      const body = { ...base, ...(x.files.length ? { attachments: x.files.map((f) => f.attachmentId!) } : {}) };
      const out = await submitOrQueue({ online, queue, kind: 'message_send', path: messagingPaths.messages(id), body, idempotencyKey: newIdempotencyKey(), label: mt('messages'),
        send: (p, b, k) => api.create(p, b, k) });
      files.clear();
      setNote(out.kind === 'queued' ? mt('queued') : requiresAck(body.priority, x.template) ? mt('ackRequired') : null);
      refresh();
      return true;
    } catch (e) {
      // 400: the purpose (or another field) was refused; keep the draft and say so
      if (e instanceof ApiProblem && e.status === 400 && x.purposeCode) setNote(mt('purposeInvalid'));
      setErr(e); return false;
    } finally { setBusy(false); }
  };
  if (conv.error) return <Screen><ProblemView error={conv.error} onRetry={() => conv.refetch()} /></Screen>;
  const c = conv.data;
  return (
    <ChatFrame>
      <View style={{ flex: 1, backgroundColor: colors.bg }}>
      <ScrollView ref={list as never} testID="message-list" style={{ flex: 1 }} contentContainerStyle={{ padding: space.l, paddingBottom: space.l, gap: space.s }} keyboardShouldPersistTaps="handled"
        keyboardDismissMode="interactive" onContentSizeChange={() => {
          // follow the newest message (first load, new message), not when older messages are loaded above
          const newest = all[all.length - 1]?.id ?? null;
          if (newest !== lastNewest.current) { lastNewest.current = newest; list.current?.scrollToEnd({ animated: false }); }
        }}>
        {c ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
            <T variant="title" style={{ flex: 1 }} accessibilityRole="header">{c.title}</T>
            <Badge text={mt(`kind_${c.kind}` as MsgKey)} tone="neutral" />
            <Button compact kind="tertiary" title={c.muted ? mt('unmute') : mt('mute')} onPress={() => mute.mutate(!c.muted)} />
          </View>
        ) : <Skeleton rows={1} />}
        {c?.patientId ? (banner.data ? <PatientBanner p={bannerFrom(banner.data)} /> : banner.error ? <Card><T muted>{mt('patientContext')}</T></Card> : <Skeleton rows={1} />) : null}
        {c && c.routedTo.length ? <Card title={mt('routedTo')}>{c.routedTo.map((o) => <T key={o.id} variant="secondary">{o.staffName} · {o.roleLabel}</T>)}</Card> : null}
        {c ? <T variant="small" muted>{mt('members')}: {c.members.map((x) => x.displayName).join(', ')}</T> : null}
        <OrdersNotice />
        {msgs.data?.oldestSeq && (msgs.data.items.length >= 50) ? (
          <Button compact kind="tertiary" title={mt('loadingOlder')} onPress={async () => { const p = await m.messages(id, (older[0]?.seq ?? msgs.data!.oldestSeq!)); setOlder(mergeMessages(p.items, older)); }} />
        ) : null}
        {msgs.isPending ? <Skeleton /> : all.length === 0 ? <Empty text={mt('noMessages')} icon="chatbubble-ellipses-outline" /> : all.map((x) => (
          <MessageBubble key={x.id} m={x} canChart={canChart && x.kind === 'user'} onAck={() => ack.mutate(x.id)}
            onResolve={c && isSharedMessage(x, c.patientId) ? (status) => resolve.mutate({ mid: x.id, status }) : undefined}
            resolving={resolve.isPending && resolve.variables?.mid === x.id} onChart={() => chart.mutate(x.id)} onLongPress={() => askHide(x.id)}
            token={files.token} onOpenImage={setViewing} onOpenDocument={(a) => void openDocument(a, files.token, mt)}
            onOpenItem={(pos) => router.push({ pathname: '/(staff)/quoted-item', params: { message: x.id, position: String(pos) } })} />
        ))}
        {note ? <Toast text={note} tone="info" /> : null}
        {err || ack.error || chart.error ? <ProblemView error={err ?? ack.error ?? chart.error} /> : null}
        {resolve.error && !resolutionNote(resolve.error) ? <ProblemView error={resolve.error} /> : null}
      </ScrollView>
      </View>
      <Composer onSend={send} busy={busy} files={files} purposes={pl.purposes} purposesState={pl.state} onRetryPurposes={() => purposes.refetch()} configuredPurposes={pl.configured}
        patientId={c ? (c.patientId ?? null) : undefined} picker={(close, pick) => <StaffItemPicker onClose={close} onPick={pick} patientId={c?.patientId ?? null} />} />
      {viewing ? <ImageViewer a={viewing} token={files.token} onClose={() => setViewing(null)}
        onShare={() => void shareOutside(viewing, files.token).then((ok) => { if (!ok) Alert.alert(viewing.fileName, mt('shareBlocked')); }).catch(() => undefined)} /> : null}
    </ChatFrame>
  );
}

function fetchBanner(api: ReturnType<typeof useApp>['api'], patientId: string) {
  return api.get<{ fullName: string; ageYears: number; sex: string; mrn: string; allergies: string[]; allergiesRecorded: boolean; precautions?: string[]; dateOfBirth?: string | null }>(
    `/api/v1/patient-access/patients/${encodeURIComponent(patientId)}/banner`);
}

// ---- attach picker (staff) ----
type StaffType = 'lab_result' | 'encounter' | 'vitals' | 'emar_entry' | 'invoice';
const STAFF_TYPES: StaffType[] = ['lab_result', 'encounter', 'vitals', 'emar_entry', 'invoice'];

/** "Attach from Medicabria": the caller's accessible patients, then that patient's records the caller can list (server checks again on send and per reader). */
export function StaffItemPicker({ onClose, onPick, patientId }: { onClose: () => void; onPick: (it: PickedItem) => void; patientId: string | null }) {
  const { lang, mt } = useMt();
  const { ep } = useApp();
  const [pid, setPid] = useState<string | null>(patientId);
  const [pname, setPname] = useState<string>('');
  const [q, setQ] = useState('');
  const [type, setType] = useState<StaffType>('lab_result');
  const search = useQuery({ queryKey: ['messaging', 'pickPatient', q], queryFn: () => ep.lookupPatients(q), enabled: !pid && q.trim().length >= 3, retry: false });
  const load = async (): Promise<PickedItem[]> => {
    if (!pid) return [];
    switch (type) {
      case 'lab_result': return (await ep.labOrdersFor(pid)).items.map((o) => ({ type, id: o.id, label: `${o.testName} · ${formatDate(o.requestedAt, lang)}` }));
      case 'encounter': return (await ep.patientEncounters(pid)).items.map((o) => ({ type, id: o.id, label: `${formatDate(o.date, lang)}${o.chiefComplaint ? ` · ${o.chiefComplaint}` : ''}` }));
      case 'vitals': return (await ep.vitalsHistory(pid)).items.filter((v) => typeof v.id === 'string').map((v) => ({ type, id: `${pid}:${String(v.id)}`, label: formatDate(v.recordedAt, lang, 'relative') }));
      case 'emar_entry': {
        const seen = new Set<string>();
        return (await ep.emarFor(pid)).filter((t) => (seen.has(t.orderId) ? false : (seen.add(t.orderId), true))).map((t) => ({ type, id: t.orderId, label: formatDate(t.scheduledAt, lang, 'relative') }));
      }
      case 'invoice': return (await ep.invoicesFor(pid)).items.map((o) => ({ type, id: o.id, label: o.invoiceNumber }));
    }
  };
  return (
    <PickerShell title={mt('attachTitle')} onClose={onClose}>
      {!pid ? (
        <>
          <Field label={mt('pickPatient')} placeholder={mt('searchPatient')} value={q} onChangeText={setQ} autoCorrect={false} />
          {search.data ? (search.data.items.length ? <Section>{search.data.items.map((r, i) => (
            <Row key={r.patientId} title={r.fullName} subtitle={`${r.ageYears} · ${r.sex} · ${mt('mrn')} ${r.mrn}`} onPress={() => { setPid(r.patientId); setPname(r.fullName); }} last={i === search.data.items.length - 1} />
          ))}</Section> : <Empty text={mt('noRecords')} />) : search.error ? <ProblemView error={search.error} /> : null}
        </>
      ) : (
        <>
          {pname ? <Row title={pname} subtitle={mt('patientContext')} right={patientId ? undefined : <Button compact kind="tertiary" title={mt('remove')} onPress={() => setPid(null)} />} last /> : null}
          <Segmented label={mt('pickType')} value={type} onChange={setType} options={STAFF_TYPES.slice(0, 3).map((x) => ({ value: x, label: itemLabel(lang, x) }))} />
          <Segmented label={mt('pickType')} value={type} onChange={setType} options={STAFF_TYPES.slice(3).map((x) => ({ value: x, label: itemLabel(lang, x) }))} />
          <PickList queryKey={['messaging', 'pick', pid, type]} load={load} onPick={onPick} />
        </>
      )}
    </PickerShell>
  );
}

// ---- new conversation ----
export function NewConversationScreen({ initialKind }: { initialKind?: ConversationKind }) {
  const { lang, mt } = useMt();
  const m = useMessaging();
  const { ep } = useApp();
  const [kind, setKind] = useState<ConversationKind>(initialKind ?? 'direct');
  const [title, setTitle] = useState('');
  const [department, setDepartment] = useState('');
  const [q, setQ] = useState('');
  const [picked, setPicked] = useState<StaffEntry[]>([]);
  const [pq, setPq] = useState('');
  const [patient, setPatient] = useState<{ id: string; name: string } | null>(null);
  const [purpose, setPurpose] = useState('');
  useChatCaptureLock();
  const dir = useQuery({ queryKey: ['messaging', 'directory', q], queryFn: () => m.directory(q.trim()), enabled: q.trim().length >= 2, retry: false });
  const onCall = useQuery({ queryKey: ['messaging', 'onCall', department], queryFn: () => m.onCall(department.trim() || undefined), enabled: kind === 'consult' && department.trim().length >= 2, retry: false });
  const pats = useQuery({ queryKey: ['messaging', 'pickPatient', pq], queryFn: () => ep.lookupPatients(pq), enabled: pq.trim().length >= 3 && !patient, retry: false });
  const create = useMutation({
    mutationFn: () => m.create({
      kind, title: title.trim() || null, department: department.trim() || null, patientId: patient?.id ?? null,
      members: picked.map((p) => ({ actorId: p.actorId, displayName: p.displayName })),
      breakGlassPurpose: kind === 'care_team' && purpose.trim() ? purpose.trim() : null,
    }, newIdempotencyKey()),
    onSuccess: (c) => router.replace(`/(staff)/conversation/${c.id}`),
  });
  const ok = kind === 'direct' ? picked.length === 1 : kind === 'care_team' ? !!patient : kind === 'consult' || kind === 'department' ? department.trim().length >= 2 && (kind === 'consult' || title.trim().length > 0) : title.trim().length > 0 && picked.length > 0;
  const toggle = (s: StaffEntry) => setPicked(kind === 'direct' ? [s] : picked.some((x) => x.actorId === s.actorId) ? picked.filter((x) => x.actorId !== s.actorId) : [...picked, s]);
  const kinds: ConversationKind[] = ['direct', 'group', 'care_team', 'department', 'consult'];
  return (
    <Screen actionBar={<Button title={mt('start')} icon="chatbubbles-outline" disabled={!ok} busy={create.isPending} onPress={() => create.mutate()} />}>
      <T variant="small" muted>{mt('chooseKind')}</T>
      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: space.s }}>
        {kinds.map((k) => <Button key={k} compact kind={k === kind ? 'primary' : 'secondary'} title={mt(`kind_${k}` as MsgKey)} onPress={() => { setKind(k); if (k === 'direct') setPicked(picked.slice(0, 1)); }} />)}
      </ScrollView>
      <Card>
        {kind !== 'direct' && kind !== 'care_team' ? <Field label={mt('title')} value={title} onChangeText={setTitle} maxLength={200} /> : null}
        {kind === 'department' || kind === 'consult' ? <Field label={mt('department')} value={department} onChangeText={setDepartment} maxLength={120} /> : null}
        {kind === 'care_team' ? (patient ? <Row title={patient.name} subtitle={mt('carePatient')} right={<Button compact kind="tertiary" title={mt('remove')} onPress={() => setPatient(null)} />} last /> : (
          <>
            <Field label={mt('carePatient')} placeholder={mt('searchPatient')} value={pq} onChangeText={setPq} autoCorrect={false} />
            {pats.data?.items.map((r, i) => <Row key={r.patientId} title={r.fullName} subtitle={`${r.ageYears} · ${r.sex} · ${mt('mrn')} ${r.mrn}`} onPress={() => setPatient({ id: r.patientId, name: r.fullName })} last={i === pats.data!.items.length - 1} />)}
          </>
        )) : null}
      </Card>
      {kind === 'consult' && onCall.data ? (
        <Card title={mt('onCall')}>{onCall.data.length ? onCall.data.map((o) => <T key={o.id} variant="secondary">{o.staffName} · {o.roleLabel} · {formatDate(o.endsAt, lang, 'time')}</T>) : <T muted>{mt('noOnCall')}</T>}</Card>
      ) : null}
      <Section title={`${mt('directory')}${picked.length ? ` · ${picked.length}` : ''}`}>
        <Field label={mt('search')} placeholder={mt('searchStaff')} value={q} onChangeText={setQ} autoCorrect={false} />
        {picked.map((p) => <Row key={`p-${p.actorId}`} leading={<Ionicons name="checkmark-circle" size={22} color={colors.success} />} title={p.displayName} subtitle={[p.title, p.department].filter(Boolean).join(' · ')} onPress={() => toggle(p)} />)}
        <QueryView q={dir}>{(d) => d.length === 0 ? <Empty text={mt('noStaff')} icon="people-outline" /> : <>{d.filter((s) => !picked.some((p) => p.actorId === s.actorId)).map((s, i, arr) => (
          <Row key={s.actorId} leading={<Avatar name={s.displayName} />} title={s.displayName} subtitle={[s.title, s.department, s.staffNumber].filter(Boolean).join(' · ')} onPress={() => toggle(s)} last={i === arr.length - 1} />
        ))}</>}</QueryView>
      </Section>
      {kind === 'care_team' && create.error instanceof ApiProblem && create.error.status === 403 ? (
        <Card title={mt('breakGlass')}>
          <T variant="small" muted>{mt('notOnCareTeam')}</T>
          <Field label={mt('breakGlassPurpose')} value={purpose} onChangeText={setPurpose} maxLength={500} multiline />
          <T variant="small" muted>{mt('breakGlassHint')}</T>
          <Button kind="danger" title={mt('breakGlass')} icon="warning-outline" disabled={!breakGlassPurposeOk(purpose)} busy={create.isPending} onPress={() => create.mutate()} />
        </Card>
      ) : create.error ? <ProblemView error={create.error} /> : null}
    </Screen>
  );
}

// ---- quoted item detail ----
export function StaffQuotedItemScreen({ messageId, position }: { messageId: string; position: number }) {
  const { mt } = useMt();
  const m = useMessaging();
  useChatCaptureLock();
  const q = useQuery({ queryKey: ['messaging', 'item', messageId, position], queryFn: () => m.openItem(messageId, position), retry: false, gcTime: 0 });
  return (
    <Screen title={mt('itemDetail')}>
      <Card>{q.data ? <OpenedItemView item={q.data} /> : q.error ? <ProblemView error={q.error} onRetry={() => q.refetch()} /> : <Skeleton />}</Card>
    </Screen>
  );
}

export { PriorityBadge };
