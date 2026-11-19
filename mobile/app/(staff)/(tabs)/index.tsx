import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { canOpen, ROLE_LABELS, primaryRole, workQueuesFor } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Button, Card, Grid, Screen, Stat, T } from '../../../src/ui/components';
import { SyncBanner } from '../../../src/ui/SyncBanner';
import { space } from '../../../src/ui/theme';

const count = (n: number | undefined, more?: boolean) => (n === undefined ? '–' : `${n}${more ? '+' : ''}`);

/** Role dashboard: the same widgets as the web role dashboards, one per endpoint the role may read. */
export default function Dashboard() {
  const { t, lang } = useI18n();
  const { user, ep } = useApp();
  const roles = user?.roles ?? [];
  const role = primaryRole(roles);
  const in4h = new Date(Date.now() + 4 * 3600_000).toISOString();

  const queue = useQuery({ queryKey: ['tickets', 'waiting'], queryFn: () => ep.tickets({ status: 'waiting' }), enabled: canOpen(roles, 'queue') });
  const emar = useQuery({ queryKey: ['emar', 'due'], queryFn: () => ep.emarDue(in4h), enabled: canOpen(roles, 'emar') });
  const inbox = useQuery({ queryKey: ['inbox', 'summary'], queryFn: ep.inboxSummary, enabled: canOpen(roles, 'inbox') });
  const lab = useQuery({ queryKey: ['lab', 'open'], queryFn: () => ep.labOrders(), enabled: canOpen(roles, 'labWorklist') && roles.includes('lab_technician') });
  const myQueue = workQueuesFor(roles).filter((q) => q !== 'admission')[0];
  const work = useQuery({ queryKey: ['work', myQueue], queryFn: () => ep.workQueue(myQueue!), enabled: !!myQueue });
  const inv = useQuery({ queryKey: ['invoices', 'issued'], queryFn: () => ep.invoices('issued'), enabled: roles.includes('cashier') });

  const refetchAll = () => { [queue, emar, inbox, lab, work, inv].forEach((q) => q.refetch()); };
  const pending = inbox.data?.counts.filter((c) => c.status === 'pending').reduce((a, c) => a + c.count, 0);
  const labOpen = lab.data?.items.filter((o) => o.status !== 'completed' && o.status !== 'cancelled');

  return (
    <Screen onRefresh={refetchAll} refreshing={false} footer>
      <View style={{ marginTop: space.xl }}>
        <T variant="title" accessibilityRole="header">{t('hello')}, {user?.name}</T>
        {role ? <T muted>{ROLE_LABELS[role][lang]}</T> : null}
      </View>
      <SyncBanner />
      <Grid>
        {canOpen(roles, 'queue') ? <Stat label={t('queueWaiting')} value={count(queue.data?.items.length, !!queue.data?.nextCursor)} onPress={() => router.push('/(staff)/(tabs)/queue')} /> : null}
        {canOpen(roles, 'emar') ? <Stat label={t('emarDueNext')} value={count(emar.data?.length)} tone={emar.data?.some((d) => d.withinWindow === false) ? 'warning' : 'neutral'} onPress={() => router.push('/(staff)/emar')} /> : null}
        {canOpen(roles, 'inbox') ? <Stat label={t('inboxPending')} value={count(pending)} onPress={() => router.push('/(staff)/inbox')} /> : null}
        {lab.data ? <Stat label={t('labPending')} value={count(labOpen?.length, !!lab.data.nextCursor)} tone={lab.data.items.some((o) => o.hasCriticalResult) ? 'danger' : 'neutral'} onPress={() => router.push('/(staff)/lab')} /> : null}
        {myQueue ? <Stat label={`${t('worklistOpen')} · ${myQueue}`} value={count(work.data?.items.length, !!work.data?.nextCursor)} onPress={() => router.push(myQueue === 'pharmacy' ? '/(staff)/pharmacy' : `/(staff)/worklist/${myQueue}`)} /> : null}
        {inv.data ? <Stat label={t('invoicesOpen')} value={count(inv.data.items.length, !!inv.data.nextCursor)} /> : null}
      </Grid>
      <Card title={t('quickActions')} style={{ gap: space.s }}>
        {canOpen(roles, 'queue') ? <Button kind="secondary" title={t('triage')} onPress={() => router.push('/(staff)/(tabs)/queue')} /> : null}
        {canOpen(roles, 'patientRegister') ? <Button kind="secondary" title={t('registerPatient')} onPress={() => router.push('/(staff)/register')} /> : null}
        {canOpen(roles, 'emar') ? <Button kind="secondary" title={t('emarDue')} onPress={() => router.push('/(staff)/emar')} /> : null}
        {canOpen(roles, 'verifyDocument') ? <Button kind="secondary" title={t('verifyDocument')} onPress={() => router.push('/verify')} /> : null}
      </Card>
    </Screen>
  );
}
