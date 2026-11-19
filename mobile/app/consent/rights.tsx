import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { Alert, Platform, View } from 'react-native';
import { newIdempotencyKey } from '../../src/api/client';
import { useApp } from '../../src/AppProvider';
import { useI18n } from '../../src/i18n';
import { Badge, Button, Card, Field, NotAvailable, ProblemView, Row, Screen, Section, Skeleton, T, Toast } from '../../src/ui/components';
import { space } from '../../src/ui/theme';
import { toProblemInfo } from '../../src/api/problem';
import { usePolicy, useShellApi } from '../../src/shell/hooks';
import type { PrivacyType } from '../../src/shell/api';
import { useST } from '../../src/shell/strings';

/** Patient privacy rights: request a copy of my data / account deletion. The clinic processes each request (recorded and audited server-side). */
export default function PrivacyRights() {
  const { t, lang } = useST();
  const { t: at } = useI18n();
  const { user } = useApp();
  const s = useShellApi();
  const qc = useQueryClient();
  const { policy } = usePolicy(true);
  const list = useQuery({ queryKey: ['shell', 'privacyRequests', user?.subject], queryFn: s.privacyRequests, retry: false });
  const [note, setNote] = useState('');
  const [done, setDone] = useState<string | null>(null);
  // one key per intent, kept across retries so a timeout never creates a second request
  const keys = useRef<Partial<Record<PrivacyType, string>>>({});
  const send = useMutation({
    mutationFn: (type: PrivacyType) => s.requestPrivacy(type, note, (keys.current[type] ??= newIdempotencyKey())),
    onSuccess: (r, type) => {
      const already = list.data?.some((x) => x.id === r.id);
      keys.current[type] = undefined;
      setNote('');
      setDone(already ? t('requestAlreadyOpen') : t('requestRecorded'));
      qc.invalidateQueries({ queryKey: ['shell', 'privacyRequests'] });
    },
  });
  const ask = (type: PrivacyType) => {
    setDone(null);
    if (type === 'export' || Platform.OS === 'web') { send.mutate(type); return; }
    Alert.alert(t('requestDeletion'), t('confirmDeletion'), [{ text: at('cancel'), style: 'cancel' }, { text: t('sendRequestBtn'), style: 'destructive', onPress: () => send.mutate(type) }]);
  };
  if (list.error && toProblemInfo(list.error).kind === 'not_found') return <Screen><NotAvailable /></Screen>;
  const fmt = (iso: string) => new Date(iso).toLocaleDateString(lang === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
  return (
    <Screen footer>
      <T variant="secondary" muted style={{ marginTop: space.l }}>{t('privacyRightsIntro')}</T>
      {done ? <Toast text={done} /> : null}
      {send.isError ? <ProblemView error={send.error} /> : null}
      <Card>
        <Field label={t('noteOptional')} value={note} onChangeText={setNote} maxLength={500} multiline />
        <View style={{ gap: space.s }}>
          <T variant="small" muted>{t('requestExportBody')}</T>
          <Button kind="secondary" icon="download-outline" title={t('requestExport')} busy={send.isPending && send.variables === 'export'} onPress={() => ask('export')} />
          <T variant="small" muted style={{ marginTop: space.m }}>{t('requestDeletionBody')}</T>
          <Button kind="danger" title={t('requestDeletion')} busy={send.isPending && send.variables === 'deletion'} onPress={() => ask('deletion')} />
        </View>
      </Card>
      <Section title={t('myRequests')}>
        {list.isPending ? <Skeleton rows={2} /> : list.error ? <ProblemView error={list.error} onRetry={() => list.refetch()} />
          : (list.data ?? []).length === 0 ? <T muted style={{ padding: space.l }}>{t('noRequests')}</T>
          : (list.data ?? []).map((r, i, a) => (
            <Row key={r.id} last={i === a.length - 1} title={t(r.type === 'export' ? 'rq_export' : 'rq_deletion')} subtitle={fmt(r.createdAt)}
              right={<Badge text={t(`rs_${r.status}`)} tone={r.status === 'completed' ? 'success' : r.status === 'rejected' ? 'danger' : 'info'} />} />
          ))}
      </Section>
      {policy?.acceptedVersion && policy.acceptedAt ? (
        <Section title={t('policyAccepted')}>
          <Row last title={t('consentTitle')} subtitle={t('policyAcceptedOn', { v: policy.acceptedVersion, d: fmt(policy.acceptedAt) })} />
        </Section>
      ) : null}
    </Screen>
  );
}
