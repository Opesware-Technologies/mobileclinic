import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { Badge, Button, Card, Field, NotAvailable, ProblemView, Row, Screen, Section, Skeleton, T, Toast, useWide } from '../../ui/components';
import { colors, space } from '../../ui/theme';
import { dateTime } from '../format';
import Ionicons from '@expo/vector-icons/Ionicons';
import { useQuery } from '@tanstack/react-query';
import { Modal } from 'react-native';
import { useItem, useMarkRead, useMessages, usePatientApi, usePid, useSendMessage } from '../hooks';
import { OpenedItemView, PickList, PickerShell, QuotedItemCard, itemIcon, type PickedItem } from '../../messaging/ui';
import { itemLabel, useMt } from '../../messaging/strings';
import { Segmented } from '../../ui/components';
import { usePT } from '../strings';
import { DetailFrame, DetailHeader, isUnavailable, ListState, SelectPrompt, SplitView, type Mode, LeadIcon } from '../ui';

export function InboxScreen() {
  const { t, lang } = usePT();
  const q = useMessages();
  const wide = useWide();
  const [sel, setSel] = useState<string | null>(null);
  const open = (id: string) => (wide ? setSel(id) : router.push(`/(patient)/message/${id}`));
  const cur = sel ?? q.data?.items[0]?.id;
  const compose = () => router.push('/(patient)/compose');
  return (
    <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching} actionBar={<Button title={t('compose')} icon="create-outline" onPress={compose} />}>
      <SplitView
        list={<ListState q={q} empty={t('noMessages')} emptyIcon="mail-outline" what={t('messages')}>{(items) => (
          <Section>{items.map((m, i) => (
            <Row key={m.id} title={m.subject} subtitle={`${m.outgoing ? t('you') : m.from === 'Care team' ? t('careTeam') : m.from} · ${dateTime(m.sentAt, lang)}`} onPress={() => open(m.id)} last={i === items.length - 1}
              accessibilityLabel={`${m.read ? '' : `${t('unread')}, `}${m.subject}`}
              leading={<LeadIcon name={m.outgoing ? 'arrow-redo-outline' : m.read ? 'mail-open-outline' : 'mail-unread-outline'} muted={m.read} />}
              right={!m.read ? <Badge text={t('newBadge')} tone="info" /> : undefined} />
          ))}</Section>
        )}</ListState>}
        detail={cur ? <MessageDetail id={cur} mode="inline" /> : <SelectPrompt />} />
    </Screen>
  );
}

export function MessageDetail({ id, mode }: { id: string; mode: Mode }) {
  const { t, lang } = usePT();
  const q = useItem(useMessages(), id);
  const m = q.data;
  const mark = useMarkRead();
  useEffect(() => { if (m && !m.read && !m.outgoing && !mark.isPending) mark.mutate(m.id); }, [m?.id, m?.read]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!m) return <DetailFrame mode={mode}>{q.isPending ? <Card><Skeleton /></Card> : <ProblemView error={q.error ?? new Error(t('noMessages'))} onRetry={() => q.refetch()} />}</DetailFrame>;
  return (
    <DetailFrame mode={mode} actions={!m.outgoing ? <Button kind="secondary" title={t('reply')} icon="arrow-undo-outline" onPress={() => router.push({ pathname: '/(patient)/compose', params: { subject: `Re: ${m.subject}` } })} /> : undefined}>
      <DetailHeader overline={`${t('from')} ${m.outgoing ? t('you') : m.from === 'Care team' ? t('careTeam') : m.from}`} title={m.subject} subtitle={dateTime(m.sentAt, lang)} icon="mail-open" />
      <Card><T style={{ lineHeight: 26 }}>{m.body}</T>
        {(m.items ?? []).map((it) => <QuotedItemCard key={it.position} label={it.label} onPress={() => router.push({ pathname: '/(patient)/quoted-item', params: { message: m.id, position: String(it.position) } })} />)}
      </Card>
    </DetailFrame>
  );
}

export function ComposeScreen({ initialSubject }: { initialSubject?: string }) {
  const { t } = usePT();
  const [subject, setSubject] = useState(initialSubject ?? '');
  const [body, setBody] = useState('');
  const m = useSendMessage();
  const { lang, mt } = useMt();
  const [items, setItems] = useState<PickedItem[]>([]);
  const [picking, setPicking] = useState(false);
  const ok = subject.trim().length >= 3 && body.trim().length >= 3;
  if (m.isSuccess) return <Screen actionBar={<Button title={t('inbox')} onPress={() => router.back()} />}><Toast text={t('sent')} /></Screen>;
  return (
    <Screen actionBar={<Button title={t('send')} icon="send" haptic disabled={!ok} busy={m.isPending} onPress={() => m.mutate({ subject: subject.trim(), body: body.trim(), items: items.map(({ type, id }) => ({ type, id })) })} />}>
      <View style={{ flexDirection: 'row', gap: space.s, backgroundColor: colors.infoBg, borderRadius: 12, padding: space.m }}>
        <T variant="secondary" style={{ color: colors.info, flex: 1 }}>{t('messageHint')}</T>
      </View>
      <Card>
        <Field label={t('subject')} value={subject} onChangeText={setSubject} maxLength={120} error={subject.trim().length >= 3 ? null : t('reasonRequired')} />
        <Field label={t('message')} value={body} onChangeText={setBody} multiline maxLength={2000} error={body.trim().length >= 3 ? null : t('reasonRequired')} style={{ minHeight: 160, textAlignVertical: 'top', paddingTop: space.m }} />
      </Card>
      <Card>
        {items.map((it, i) => (
          <Row key={`${it.type}:${it.id}`} leading={<Ionicons name={itemIcon(it.type)} size={20} color={colors.navy} />} title={itemLabel(lang, it.type)} subtitle={it.label}
            right={<Button compact kind="tertiary" title={mt('remove')} onPress={() => setItems(items.filter((_, j) => j !== i))} />} last={i === items.length - 1} />
        ))}
        <Button kind="secondary" icon="add" title={mt('attach')} disabled={items.length >= 5} onPress={() => setPicking(true)} />
      </Card>
      <Modal visible={picking} animationType="slide" presentationStyle="pageSheet" onRequestClose={() => setPicking(false)}>
        <View style={{ flex: 1, backgroundColor: colors.bg }}>
          <OwnRecordsPicker onClose={() => setPicking(false)} onPick={(it) => { if (!items.some((x) => x.type === it.type && x.id === it.id)) setItems([...items, it].slice(0, 5)); setPicking(false); }} />
        </View>
      </Modal>
      {m.error ? (isUnavailable(m.error) ? <NotAvailable what={t('messages')} /> : <ProblemView error={m.error} />) : null}
    </Screen>
  );
}

type OwnType = 'lab_result' | 'imaging_report' | 'prescription' | 'invoice' | 'appointment' | 'document';
const OWN_TYPES: OwnType[] = ['lab_result', 'imaging_report', 'prescription', 'invoice', 'appointment', 'document'];

/** "Attach from Medicabria" for patients: the patient's OWN released records only (the server re-checks linkage and release on send and on read). */
export function OwnRecordsPicker({ onClose, onPick }: { onClose: () => void; onPick: (it: PickedItem) => void }) {
  const { lang, mt } = useMt();
  const papi = usePatientApi();
  const pid = usePid();
  const [type, setType] = useState<OwnType>('lab_result');
  const load = async (): Promise<PickedItem[]> => {
    if (!pid) return [];
    switch (type) {
      case 'lab_result': return (await papi.labResults(pid)).items.map((r) => ({ type, id: r.id, label: r.testName }));
      case 'imaging_report': return (await papi.imagingResults(pid)).items.map((r) => ({ type, id: r.id, label: `${r.studyType}${r.bodyPart ? ` · ${r.bodyPart}` : ''}` }));
      case 'prescription': {
        const seen = new Set<string>();
        return (await papi.prescriptions(pid)).items.map((r) => ({ type, id: r.id.split(':')[0]!, label: r.drugName })).filter((x) => (seen.has(x.id) ? false : (seen.add(x.id), true)));
      }
      case 'invoice': return (await papi.invoices(pid)).items.map((r) => ({ type, id: r.id, label: r.invoiceNumber }));
      case 'appointment': return (await papi.appointments(pid)).items.map((r) => ({ type, id: r.id, label: dateTime(r.startsAt, lang) }));
      case 'document': return (await papi.documents(pid)).items.map((r) => ({ type, id: r.id, label: r.title }));
    }
  };
  return (
    <PickerShell title={mt('attachTitle')} onClose={onClose}>
      <Segmented label={mt('pickType')} value={type} onChange={setType} options={OWN_TYPES.slice(0, 3).map((x) => ({ value: x, label: itemLabel(lang, x) }))} />
      <Segmented label={mt('pickType')} value={type} onChange={setType} options={OWN_TYPES.slice(3).map((x) => ({ value: x, label: itemLabel(lang, x) }))} />
      <PickList queryKey={['portal', pid, 'pick', type]} load={load} onPick={onPick} />
    </PickerShell>
  );
}

/** A quoted item opened by the patient (server re-authorises: own released data only). */
export function QuotedItemScreen({ messageId, position }: { messageId: string; position: number }) {
  const { mt } = useMt();
  const papi = usePatientApi();
  const pid = usePid();
  const q = useQuery({ queryKey: ['portal', pid, 'quoted', messageId, position], queryFn: () => papi.openItem(pid!, messageId, position), enabled: !!pid, retry: false, gcTime: 0 });
  return (
    <Screen title={mt('itemDetail')}>
      <Card>{q.data ? <OpenedItemView item={q.data} /> : q.error ? <ProblemView error={q.error} onRetry={() => q.refetch()} /> : <Skeleton />}</Card>
    </Screen>
  );
}
