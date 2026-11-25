/**
 * Patient notifications (opened from the header bell). The portal has no per-user inbox with read state, so the list is
 * built from the existing feeds (see patientFeed); the clinic's sent reminders (GET .../portal/patients/{id}/notifications) are listed for reference.
 */
import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { Avatar, Badge, Empty, ProblemView, Row, Screen, Section, Skeleton, T } from '../../ui/components';
import { formatDate } from '../../ui/format';
import { patientFeed, type PatientFeedItem, type PatientFeedKind, type PortalNote } from '../../notifications/logic';
import { useNt } from '../../notifications/strings';
import { useAppointments, useImaging, useInvoices, useMessages, usePatientApi, usePid, useResults } from '../hooks';

const ICON: Record<PatientFeedKind, 'mail-unread-outline' | 'flask-outline' | 'scan-outline' | 'calendar-outline' | 'card-outline' | 'chatbox-ellipses-outline'> = {
  message: 'mail-unread-outline', result: 'flask-outline', imaging: 'scan-outline', visit: 'calendar-outline', bill: 'card-outline', sent: 'chatbox-ellipses-outline',
};

/** Shared by the screen and the header bell so both count the same thing. */
export function usePatientFeed() {
  const { n } = useNt();
  const pid = usePid();
  const papi = usePatientApi();
  const msgs = useMessages(); const results = useResults(); const imaging = useImaging(); const appts = useAppointments(); const bills = useInvoices();
  const sent = useQuery({ queryKey: ['portal', pid, 'notifications'], queryFn: () => papi.notifications(pid!), enabled: !!pid, retry: false });
  const items = patientFeed({
    messages: msgs.data?.items, results: results.data?.items, imaging: imaging.data?.items, appointments: appts.data?.items, invoices: bills.data?.items,
    sent: (sent.data?.items ?? []) as unknown as PortalNote[],
  }, { newResult: n('newResult'), newImaging: n('newImaging'), visitSoon: n('visitSoon'), billDue: n('billDue'), sentReminder: n('sentReminder') });
  const core = [msgs, results, appts, bills];
  return {
    items, pending: core.some((q) => q.isPending && q.fetchStatus !== 'idle'), error: core.find((q) => q.error)?.error ?? null,
    refetch: () => { [msgs, results, imaging, appts, bills, sent].forEach((q) => q.refetch()); }, refreshing: msgs.isRefetching,
  };
}

export function NotificationsScreen() {
  const { n, lang } = useNt();
  const f = usePatientFeed();
  const row = (x: PatientFeedItem, last: boolean) => (
    <Row key={x.key} last={last} leading={<Avatar icon={ICON[x.kind]} />} title={x.title}
      subtitle={[x.subtitle, x.kind === 'sent' ? n('fromClinic') : null, formatDate(x.at, lang, 'relative')].filter(Boolean).join(' · ')}
      right={x.unread ? <Badge text={n('unreadBadge')} tone="info" /> : undefined}
      onPress={x.route ? () => router.push(x.route as never) : undefined} />
  );
  const attention = f.items.filter((x) => x.kind !== 'sent');
  const sent = f.items.filter((x) => x.kind === 'sent');
  return (
    <Screen onRefresh={f.refetch} refreshing={f.refreshing}>
      {f.error ? <ProblemView error={f.error} onRetry={f.refetch} /> : null}
      {f.pending ? <Section><Skeleton rows={3} /></Section> : f.items.length === 0 ? <Empty title={n('allCaughtUp')} text={n('allCaughtUpBody')} icon="notifications-outline" /> : <>
        {attention.length ? <Section title={n('needsAttention')}>{attention.map((x, i) => row(x, i === attention.length - 1))}</Section> : null}
        {sent.length ? <Section title={n('reminders')}>{sent.map((x, i) => row(x, i === sent.length - 1))}</Section> : null}
      </>}
      <T variant="small" muted>{n('patientGap')}</T>
    </Screen>
  );
}
