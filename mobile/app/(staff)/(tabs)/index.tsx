import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen, ROLE_LABELS, primaryRole, workQueuesFor } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Avatar, Grid, Hero, HeroPill, Row, Screen, Section, Stat } from '../../../src/ui/components';
import { tileRoute, TileStat, UnavailableTiles } from '../../../src/ui/DashboardTiles';
import { SyncBanner } from '../../../src/ui/SyncBanner';
import { TodayShiftTile } from '../../../src/shifts/ui';
import { CarePlanStaffTile } from '../../../src/careplans/ui';
import { headerFacility } from '../../../src/shell/api';
import { useFacilityNames } from '../../../src/shell/hooks';

const count = (n: number | undefined, more?: boolean) => (n === undefined ? '–' : `${n}${more ? '+' : ''}`);

/** Role home: the web dashboard widgets that have an endpoint for this role, then the role's next actions. */
export default function Dashboard() {
  const { t, lang } = useI18n();
  const { user, ep, online, queue: wq, facilityId } = useApp();
  const names = useFacilityNames();
  const facilityName = headerFacility(facilityId, user?.facilityIds ?? [], names.data);
  const waiting = wq.pendingCount();
  const roles = user?.roles ?? [];
  const role = primaryRole(roles);
  const [in4h] = useState(() => new Date(Date.now() + 4 * 3600_000).toISOString());

  const dash = useQuery({ queryKey: ['practitionerDashboard', facilityId], queryFn: () => ep.practitionerDashboard(facilityId ?? undefined), enabled: canOpen(roles, 'roleDashboard'), retry: false });
  const legacy = !dash.data;
  const queue = useQuery({ queryKey: ['tickets', 'waiting', facilityId], queryFn: () => ep.tickets({ status: 'waiting', facilityId: facilityId ?? undefined }), enabled: canOpen(roles, 'queue') && legacy });
  const emar = useQuery({ queryKey: ['emar', 'due'], queryFn: () => ep.emarDue(in4h), enabled: canOpen(roles, 'emar') && legacy });
  const inbox = useQuery({ queryKey: ['inbox', 'summary'], queryFn: ep.inboxSummary, enabled: canOpen(roles, 'inbox') && legacy });
  const lab = useQuery({ queryKey: ['lab', 'open'], queryFn: () => ep.labOrders(), enabled: canOpen(roles, 'labWorklist') && roles.includes('lab_technician') && legacy });
  const myQueue = workQueuesFor(roles).filter((q) => q !== 'admission')[0];
  const work = useQuery({ queryKey: ['work', myQueue], queryFn: () => ep.workQueue(myQueue!), enabled: !!myQueue && legacy });
  const inv = useQuery({ queryKey: ['invoices', 'issued'], queryFn: () => ep.invoices('issued'), enabled: roles.includes('cashier') && legacy });

  const refetchAll = () => { [dash, queue, emar, inbox, lab, work, inv].forEach((q) => q.refetch()); };
  const pending = inbox.data?.counts.filter((c) => c.status === 'pending').reduce((a, c) => a + c.count, 0);
  const labOpen = lab.data?.items.filter((o) => o.status !== 'completed' && o.status !== 'cancelled');
  const overdue = emar.data?.filter((d) => d.withinWindow === false).length ?? 0;
  const exceeded = queue.data?.items.filter((x) => x.targetState === 'EXCEEDED').length ?? 0;
  const critical = lab.data?.items.filter((o) => o.hasCriticalResult).length ?? 0;

  return (
    <Screen
      hero={<Hero title={`${t('hello')}, ${user?.name ?? ''}`} subtitle={[role ? ROLE_LABELS[role][lang] : null, facilityName].filter(Boolean).join(' · ')}
        right={<HeroPill icon={online ? (waiting ? 'cloud-upload-outline' : 'cloud-done-outline') : 'cloud-offline-outline'} text={online ? (waiting ? `${waiting} ${t('syncPending')}` : t('online')) : t('offline')} />} />}
      onRefresh={refetchAll} refreshing={false} footer>
      <SyncBanner />
      <TodayShiftTile />
      <CarePlanStaffTile roles={roles} />
      <Grid>
        {dash.data?.tiles.map((tile) => <TileStat key={tile.key} tile={tile} onPress={tileRoute(tile.key) ? () => router.push(tileRoute(tile.key)!) : undefined} />)}
        {legacy ? <>
        {canOpen(roles, 'emar') ? <Stat icon="medkit-outline" label={t('emarDueNext')} value={count(emar.data?.length)} tone={overdue ? 'warning' : 'neutral'} chip={overdue ? `${overdue} ${t('overdue')}` : undefined} onPress={() => router.push('/(staff)/emar')} /> : null}
        {canOpen(roles, 'queue') ? <Stat icon="people-outline" label={t('queueWaiting')} value={count(queue.data?.items.length, !!queue.data?.nextCursor)} tone={exceeded ? 'warning' : 'neutral'} chip={exceeded ? `${exceeded} > target` : undefined} onPress={() => router.push('/(staff)/queue')} /> : null}
        {canOpen(roles, 'inbox') ? <Stat icon="create-outline" label={t('inboxPending')} value={count(pending)} onPress={() => router.push('/(staff)/(tabs)/inbox')} /> : null}
        {lab.data ? <Stat icon="flask-outline" label={t('labPending')} value={count(labOpen?.length, !!lab.data.nextCursor)} tone={critical ? 'danger' : 'neutral'} chip={critical ? `${critical} ${t('critical')}` : undefined} onPress={() => router.push('/(staff)/lab')} /> : null}
        {myQueue ? <Stat icon="list-outline" label={`${t('worklistOpen')} · ${myQueue}`} value={count(work.data?.items.length, !!work.data?.nextCursor)} onPress={() => router.push(myQueue === 'pharmacy' ? '/(staff)/pharmacy' : `/(staff)/worklist/${myQueue}`)} /> : null}
        {inv.data ? <Stat icon="cash-outline" label={t('invoicesOpen')} value={count(inv.data.items.length, !!inv.data.nextCursor)} /> : null}
        </> : null}
      </Grid>
      {dash.data ? <UnavailableTiles tiles={dash.data.tiles} /> : null}
      <Section title={t('quickActions')}>
        {canOpen(roles, 'queue') ? <Row leading={<Avatar icon="pulse-outline" tone="teal" />} title={t('triage')} subtitle={t('queueTitle')} onPress={() => router.push('/(staff)/queue')} /> : null}
        {canOpen(roles, 'emar') ? <Row leading={<Avatar icon="medkit-outline" tone="teal" />} title={t('emarDue')} onPress={() => router.push('/(staff)/emar')} /> : null}
        {canOpen(roles, 'patientRegister') ? <Row leading={<Avatar icon="person-add-outline" tone="teal" />} title={t('registerPatient')} onPress={() => router.push('/(staff)/register')} /> : null}
        {canOpen(roles, 'verifyDocument') ? <Row last leading={<Avatar icon="qr-code-outline" tone="teal" />} title={t('verifyDocument')} onPress={() => router.push('/verify')} /> : null}
      </Section>
    </Screen>
  );
}
