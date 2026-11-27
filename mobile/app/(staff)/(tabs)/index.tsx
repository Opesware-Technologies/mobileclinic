import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen, canSee, ROLE_LABELS, primaryRole, workQueuesFor, type ScreenId } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { AlertStrip } from '../../../src/home/AlertStrip';
import { alertStrip, countOpenHandovers, HOME_LIST_ROWS, homeEmptyState, homeList, homeNeedsHandovers, homeRole, PLAN, resolveSections, type SourceState, type Tile } from '../../../src/home/plan';
import { ActiveEmergencies, useActiveBroadcasts } from '../../../src/emergency/ui';
import { useHt } from '../../../src/home/strings';
import { Avatar, Badge, Empty, Hero, HeroPill, Row, Screen, Section, Skeleton } from '../../../src/ui/components';
import { SyncBanner } from '../../../src/ui/SyncBanner';
import { TodayShiftTile } from '../../../src/shifts/ui';
import { CarePlanStaffTile } from '../../../src/careplans/ui';
import { headerFacility } from '../../../src/shell/api';
import { useFacilityNames } from '../../../src/shell/hooks';
import { flowEndpoints } from '../../../src/flows/api';
import { flowText } from '../../../src/flows/strings';
import { useWorkspace } from '../../../src/workspace/hooks';
import { orderHome } from '../../../src/workspace/logic';
import { useFt } from '../../../src/flow/strings';
import { QueuePreview, ReadyList } from '../../../src/flow/ui';
import { Worklist } from '../../../src/ui/Worklist';

/**
 * Role home: pinned Emergency / Urgent alert strip, then the role's ordered sections (empty ones collapsed), today's shift and quick actions.
 * Counts come from GET /outpatient-clinical/practitioner-dashboard (tile order / severity and `alerts` used when the server sends them)
 * with the older per-module counts as fallback.
 */
export default function Dashboard() {
  const { t, lang } = useI18n();
  const { h } = useHt();
  const { user, ep, api, online, queue: wq, facilityId } = useApp();
  const names = useFacilityNames();
  const facilityName = headerFacility(facilityId, user?.facilityIds ?? [], names.data);
  const waiting = wq.pendingCount();
  const roles = user?.roles ?? [];
  const role = primaryRole(roles);
  const hr = homeRole(roles);
  const { ws } = useWorkspace();   // services of the selected facility (null = role-only)
  const can = (x: ScreenId) => canSee(roles, x, ws);
  const [in4h] = useState(() => new Date(Date.now() + 4 * 3600_000).toISOString());

  const dash = useQuery({ queryKey: ['practitionerDashboard', facilityId], queryFn: () => ep.practitionerDashboard(facilityId ?? undefined), enabled: canOpen(roles, 'roleDashboard'), retry: false });
  const feed = useQuery({ queryKey: ['myNotifications'], queryFn: () => ep.myNotifications(), enabled: canOpen(roles, 'myNotifications'), retry: false });
  const em = useActiveBroadcasts();
  const legacy = !dash.data;
  const queue = useQuery({ queryKey: ['tickets', 'waiting', facilityId], queryFn: () => ep.tickets({ status: 'waiting', facilityId: facilityId ?? undefined }), enabled: can('queue') });
  const emar = useQuery({ queryKey: ['emar', 'due'], queryFn: () => ep.emarDue(in4h), enabled: can('emar') && legacy });
  const lab = useQuery({ queryKey: ['lab', 'open'], queryFn: () => ep.labOrders(), enabled: can('labWorklist') && (roles.includes('lab_technician') || legacy) });
  const myQueue = workQueuesFor(roles, ws).filter((q) => q !== 'admission')[0];
  const work = useQuery({ queryKey: ['work', myQueue], queryFn: () => ep.workQueue(myQueue!), enabled: !!myQueue && (legacy || !roleHasTiles(hr)) });
  const inv = useQuery({ queryKey: ['invoices', 'issued'], queryFn: () => ep.invoices('issued'), enabled: roles.includes('cashier') });
  // dashboard missing (404 on older servers) or failed: "to sign" falls back to the clinician inbox summary
  const inbox = useQuery({ queryKey: ['inbox', 'summary'], queryFn: ep.inboxSummary, enabled: canOpen(roles, 'inbox') && legacy && sourceState(dash) !== 'pending', retry: false });
  // handover section (ward nurse, clinician): open handovers of the facility; only asked when the role may open handovers and its home has the section
  const handoversOn = can('handover') && homeNeedsHandovers(hr);
  const handovers = useQuery({ queryKey: ['handovers', facilityId, 'open', 'count'], queryFn: () => countOpenHandovers((cursor) => flowEndpoints(api).handovers({ facilityId, status: 'open', cursor })), enabled: handoversOn, retry: false });
  const refetchAll = () => { [dash, feed, queue, emar, lab, work, inv, inbox, em.q].forEach((q) => q.refetch()); if (handoversOn) handovers.refetch(); };
  const toSign = inbox.data?.counts.filter((c) => c.status === 'pending').reduce((a, c) => a + c.count, 0);

  const list = homeList(hr, can('queue'), workQueuesFor(roles, ws));
  const { f: fl } = useFt();
  const labOpen = lab.data?.items.filter((o) => o.status !== 'completed' && o.status !== 'cancelled').length;
  const { shown } = resolveSections(hr ? orderHome(PLAN[hr], ws) : [], dash.data?.tiles as Tile[] | undefined, {
    queue: queue.data?.items.length, breaches: queue.data?.items.filter((x) => x.targetState === 'EXCEEDED').length,
    dosesDue: emar.data?.length, dosesOverdue: emar.data?.filter((d) => d.withinWindow === false).length,
    labOpen, labCritical: lab.data?.items.filter((o) => o.hasCriticalResult).length, work: work.data?.items.length, invoices: inv.data?.items.length, toSign, handovers: handovers.data,
  });
  // active broadcasts are pinned above as full cards, so the strip does not repeat them
  const alerts = alertStrip(dash.data?.alerts, feed.data?.items, { hideEmergencyCodes: !em.off && !!em.q.data });
  const empty = homeEmptyState(sourceState(dash), [queue, emar, lab, work, inv, inbox, handovers].map(sourceState));

  return (
    <Screen
      hero={<Hero title={`${t('hello')}, ${user?.name ?? ''}`} subtitle={[role ? ROLE_LABELS[role][lang] : null, facilityName].filter(Boolean).join(' · ')}
        right={<HeroPill icon={online ? (waiting ? 'cloud-upload-outline' : 'cloud-done-outline') : 'cloud-offline-outline'} text={online ? (waiting ? `${waiting} ${t('syncPending')}` : t('online')) : t('offline')} />} />}
      onRefresh={refetchAll} refreshing={false} footer>
      <ActiveEmergencies />
      <AlertStrip alerts={alerts} />
      <SyncBanner />
      {/* P1-1: the role's actual work first (top rows with patient, priority chip and age), count sections below */}
      {list === 'triageQueue' ? <QueuePreview limit={HOME_LIST_ROWS} />
        : list === 'ready' ? <ReadyList limit={HOME_LIST_ROWS} />
        : list ? <Worklist queue={list} title={`${fl('myWork')} · ${fl(`q_${list}`)}`} limit={HOME_LIST_ROWS} onOpen={list === 'pharmacy' && can('pharmacyQueue') ? () => router.push('/(staff)/pharmacy') : undefined} /> : null}
      {shown.length ? (
        <Section>
          {shown.map((s, i) => (
            <Row key={s.id} last={i === shown.length - 1} leading={<Avatar icon={s.icon as never} />} title={h(s.id)}
              priority={s.severity === 'emergency' ? 'critical' : s.severity === 'urgent' ? 'urgent' : undefined}
              right={<Badge text={String(s.count)} tone={s.severity === 'emergency' ? 'danger' : s.severity === 'urgent' ? 'warning' : 'neutral'} />}
              accessibilityLabel={`${h(s.id)}: ${s.count}`} onPress={() => router.push(s.route as never)} />
          ))}
        </Section>
      ) : empty === 'loading' ? <Skeleton rows={3} />
        : empty === 'unavailable' ? <Empty text={h('countsUnavailable')} icon="cloud-offline-outline" />
        : <Empty text={h('allClear')} icon="checkmark-done-outline" />}
      <TodayShiftTile />
      <CarePlanStaffTile roles={roles} />
      <Section title={t('quickActions')}>
        {can('queue') ? <Row leading={<Avatar icon="pulse-outline" />} title={t('triage')} subtitle={t('queueTitle')} onPress={() => router.push('/(staff)/queue')} /> : null}
        {can('emar') ? <Row leading={<Avatar icon="medkit-outline" />} title={t('emarDue')} onPress={() => router.push('/(staff)/emar')} /> : null}
        {can('handover') ? <Row leading={<Avatar icon="swap-horizontal-outline" />} title={flowText(lang, 'handovers')} onPress={() => router.push('/(staff)/handovers')} /> : null}
        {can('patientRegister') ? <Row leading={<Avatar icon="person-add-outline" />} title={t('registerPatient')} onPress={() => router.push('/(staff)/register')} /> : null}
        {!em.off && !em.q.error ? <Row leading={<Avatar icon="megaphone-outline" />} title={h('emergencyCodes')} onPress={() => router.push('/(staff)/emergency' as never)} /> : null}
        {can('verifyDocument') ? <Row last leading={<Avatar icon="qr-code-outline" />} title={t('verifyDocument')} onPress={() => router.push('/verify')} /> : null}
      </Section>
    </Screen>
  );
}

/** A query's state for the home: disabled queries (pending and idle) are 'off'. */
const sourceState = (q: { status: 'pending' | 'error' | 'success'; fetchStatus: string }): SourceState =>
  q.status === 'pending' ? (q.fetchStatus === 'idle' ? 'off' : 'pending') : q.status;

const roleHasTiles = (r: string | null) => r === 'clinician' || r === 'triage_nurse' || r === 'pharmacist' || r === 'lab_technician';
