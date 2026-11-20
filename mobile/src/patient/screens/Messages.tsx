import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { Badge, Button, Card, Field, NotAvailable, ProblemView, Row, Screen, Section, Skeleton, T, Toast, useWide } from '../../ui/components';
import { colors, space } from '../../ui/theme';
import { dateTime } from '../format';
import { useItem, useMarkRead, useMessages, useSendMessage } from '../hooks';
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
      <Card><T style={{ lineHeight: 26 }}>{m.body}</T></Card>
    </DetailFrame>
  );
}

export function ComposeScreen({ initialSubject }: { initialSubject?: string }) {
  const { t } = usePT();
  const [subject, setSubject] = useState(initialSubject ?? '');
  const [body, setBody] = useState('');
  const m = useSendMessage();
  const ok = subject.trim().length >= 3 && body.trim().length >= 3;
  if (m.isSuccess) return <Screen actionBar={<Button title={t('inbox')} onPress={() => router.back()} />}><Toast text={t('sent')} /></Screen>;
  return (
    <Screen actionBar={<Button title={t('send')} icon="send" haptic disabled={!ok} busy={m.isPending} onPress={() => m.mutate({ subject: subject.trim(), body: body.trim() })} />}>
      <View style={{ flexDirection: 'row', gap: space.s, backgroundColor: colors.infoBg, borderRadius: 12, padding: space.m }}>
        <T variant="secondary" style={{ color: colors.info, flex: 1 }}>{t('messageHint')}</T>
      </View>
      <Card>
        <Field label={t('subject')} value={subject} onChangeText={setSubject} maxLength={120} error={subject.trim().length >= 3 ? null : t('reasonRequired')} />
        <Field label={t('message')} value={body} onChangeText={setBody} multiline maxLength={2000} error={body.trim().length >= 3 ? null : t('reasonRequired')} style={{ minHeight: 160, textAlignVertical: 'top', paddingTop: space.m }} />
      </Card>
      {m.error ? (isUnavailable(m.error) ? <NotAvailable what={t('messages')} /> : <ProblemView error={m.error} />) : null}
    </Screen>
  );
}
