import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen, ROLE_LABELS, primaryRole, workQueuesFor } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { AlertStrip } from '../../../src/home/AlertStrip';
import { alertStrip, homeRole, PLAN, resolveSections, type Tile } from '../../../src/home/plan';
import { ActiveEmergencies, useActiveBroadcasts } from '../../../src/emergency/ui';
import { useHt } from '../../../src/home/strings';
import { Avatar, Badge, Empty, Hero, HeroPill, Row, Screen, Section } from '../../../src/ui/components';
import { SyncBanner } from '../../../src/ui/SyncBanner';
import { TodayShiftTile } from '../../../src/shifts/ui';
import { headerFacility } from '../../../src/shell/api';
import { useFacilityNames } from '../../../src/shell/hooks';
import { flowText } from '../../../src/flows/strings';

/**
 * Role home: pinned Emergency / Urgent alert strip, then the role's ordered sections (empty ones collapsed), today's shift and quick actions.
 * Counts come from GET /outpatient-clinical/practitioner-dashboard (tile order / severity and `alerts` used when the server sends them)
 * with the older per-module counts as fallback.
 */
export default function Dashboard() {
  const { t, lang } = useI18n();
  const { h } = useHt();
  const { user, ep, online, queue: wq, facilityId } = useApp();
  const names = useFacilityNames();
  const facilityName = headerFacility(facilityId, user?.facilityIds ?? [], names.data);
  const waiting = wq.pendingCount();
  const roles = user?.roles ?? [];
  const role = primaryRole(roles);
  const hr = homeRole(roles);
  const [in4h] = useState(() => new Date(Date.now() + 4 * 3600_000).toISOString());

  const dash = useQuery({ queryKey: ['practitionerDashboard', facilityId], queryFn: () => ep.practitionerDashboard(facilityId ?? undefined), enabled: canOpen(roles, 'roleDashboard'), retry: false });
  const feed = useQuery({ queryKey: ['myNotifications'], queryFn: () => ep.myNotifications(), enabled: canOpen(roles, 'myNotifications'), retry: false });
  const em = useActiveBroadcasts();
  const legacy = !dash.data;
  const queue = useQuery({ queryKey: ['tickets', 'waiting', facilityId], queryFn: () => ep.tickets({ status: 'waiting', facilityId: facilityId ?? undefined }), enabled: canOpen(roles, 'queue') });
  const emar = useQuery({ queryKey: ['emar', 'due'], queryFn: () => ep.emarDue(in4h), enabled: canOpen(roles, 'emar') && legacy });
  const lab = useQuery({ queryKey: ['lab', 'open'], queryFn: () => ep.labOrders(), enabled: canOpen(roles, 'labWorklist') && (roles.includes('lab_technician') || legacy) });
  const myQueue = workQueuesFor(roles).filter((q) => q !== 'admission')[0];
  const work = useQuery({ queryKey: ['work', myQueue], queryFn: () => ep.workQueue(myQueue!), enabled: !!myQueue && (legacy || !roleHasTiles(hr)) });
  const inv = useQuery({ queryKey: ['invoices', 'issued'], queryFn: () => ep.invoices('issued'), enabled: roles.includes('cashier') });
  const refetchAll = () => { [dash, feed, queue, emar, lab, work, inv, em.q].forEach((q) => q.refetch()); };

  const labOpen = lab.data?.items.filter((o) => o.status !== 'completed' && o.status !== 'cancelled').length;
  const { shown } = resolveSections(hr ? PLAN[hr] : [], dash.data?.tiles as Tile[] | undefined, {
    queue: queue.data?.items.length, breaches: queue.data?.items.filter((x) => x.targetState === 'EXCEEDED').length,
    dosesDue: emar.data?.length, dosesOverdue: emar.data?.filter((d) => d.withinWindow === false).length,
    labOpen, labCritical: lab.data?.items.filter((o) => o.hasCriticalResult).length, work: work.data?.items.length, invoices: inv.data?.items.length,
  });
  // active broadcasts are pinned above as full cards, so the strip does not repeat them
  const alerts = alertStrip(dash.data?.alerts, feed.data?.items, { hideEmergencyCodes: !em.off && !!em.q.data });
  const loading = dash.isPending && dash.fetchStatus !== 'idle';

  return (
    <Screen
      hero={<Hero title={`${t('hello')}, ${user?.name ?? ''}`} subtitle={[role ? ROLE_LABELS[role][lang] : null, facilityName].filter(Boolean).join(' · ')}
        right={<HeroPill icon={online ? (waiting ? 'cloud-upload-outline' : 'cloud-done-outline') : 'cloud-offline-outline'} text={online ? (waiting ? `${waiting} ${t('syncPending')}` : t('online')) : t('offline')} />} />}
      onRefresh={refetchAll} refreshing={false} footer>
      <ActiveEmergencies />
      <AlertStrip alerts={alerts} />
      <SyncBanner />
      {shown.length ? (
        <Section>
          {shown.map((s, i) => (
            <Row key={s.id} last={i === shown.length - 1} leading={<Avatar icon={s.icon as never} />} title={h(s.id)}
              priority={s.severity === 'emergency' ? 'critical' : s.severity === 'urgent' ? 'urgent' : undefined}
              right={<Badge text={String(s.count)} tone={s.severity === 'emergency' ? 'danger' : s.severity === 'urgent' ? 'warning' : 'neutral'} />}
              accessibilityLabel={`${h(s.id)}: ${s.count}`} onPress={() => router.push(s.route as never)} />
          ))}
        </Section>
      ) : loading ? null : <Empty text={h('allClear')} icon="checkmark-done-outline" />}
      <TodayShiftTile />
      <Section title={t('quickActions')}>
        {canOpen(roles, 'queue') ? <Row leading={<Avatar icon="pulse-outline" />} title={t('triage')} subtitle={t('queueTitle')} onPress={() => router.push('/(staff)/queue')} /> : null}
        {canOpen(roles, 'emar') ? <Row leading={<Avatar icon="medkit-outline" />} title={t('emarDue')} onPress={() => router.push('/(staff)/emar')} /> : null}
        {canOpen(roles, 'handover') ? <Row leading={<Avatar icon="swap-horizontal-outline" />} title={flowText(lang, 'handovers')} onPress={() => router.push('/(staff)/handovers')} /> : null}
        {canOpen(roles, 'patientRegister') ? <Row leading={<Avatar icon="person-add-outline" />} title={t('registerPatient')} onPress={() => router.push('/(staff)/register')} /> : null}
        {!em.off && !em.q.error ? <Row leading={<Avatar icon="megaphone-outline" />} title={h('emergencyCodes')} onPress={() => router.push('/(staff)/emergency' as never)} /> : null}
        {canOpen(roles, 'verifyDocument') ? <Row last leading={<Avatar icon="qr-code-outline" />} title={t('verifyDocument')} onPress={() => router.push('/verify')} /> : null}
      </Section>
    </Screen>
  );
}

const roleHasTiles = (r: string | null) => r === 'clinician' || r === 'triage_nurse' || r === 'pharmacist' || r === 'lab_technician';
