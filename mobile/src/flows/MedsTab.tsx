import { useQueries, useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useApp } from '../AppProvider';
import type { EmarTask } from '../api/types';
import { useI18n } from '../i18n';
import { Avatar, Badge, Button, Empty, QueryView, Row, Section, T, type Tone } from '../ui/components';
import { formatDateTime } from './display';
import { formatInterval, medicationTimeline, prnStatuses, type MedOrder } from './meds';
import { flowLabel, useFt } from './strings';

const TONE: Record<EmarTask['status'], Tone> = { given: 'success', held: 'warning', refused: 'warning', omitted: 'danger', scheduled: 'neutral' };
const STATUS_KEY = { given: 'given', held: 'held', refused: 'refused', omitted: 'omitted', scheduled: 'scheduledS' } as const;

/**
 * C-09, read-only chart Meds tab: PRN (as-needed) orders with last given time and the order's minimum interval, then the medication history timeline
 * (drug, dose, route, what happened, when). Giving a dose (PRN included) is done in the eMAR flow, which runs the five-rights checks.
 */
export function MedsTab({ patientId }: { patientId: string }) {
  const { lang } = useI18n();
  const ft = useFt();
  const { ep } = useApp();
  const tasks = useQuery({ queryKey: ['emar', 'patient', patientId], queryFn: () => ep.emarFor(patientId) });
  const orderIds = [...new Set((tasks.data ?? []).map((t) => t.orderId))];
  const orders = useQueries({ queries: orderIds.map((oid) => ({ queryKey: ['emarOrder', oid], queryFn: () => ep.emarOrder(oid), staleTime: 60_000 })) });
  const byId = new Map<string, MedOrder>();
  orders.forEach((q) => { if (q.data?.order) byId.set(q.data.order.id, q.data.order as MedOrder); });
  const units = { h: ft('hoursShort'), min: ft('minutesShort') };
  const drug = (o: MedOrder | undefined) => (o ? `${o.drugName} ${o.doseValue} ${o.doseUnit} · ${o.route}` : '…');
  return (
    <QueryView q={tasks}>{(list) => {
      const prn = prnStatuses([...byId.values()], list);
      const timeline = medicationTimeline(list, byId);
      return (
        <>
          {prn.length > 0 ? (
            <Section title={ft('prnOrders')}>
              {prn.map((p, i) => (
                <Row key={p.order.id} last={i === prn.length - 1} leading={<Avatar icon="medkit-outline" />} title={drug(p.order)}
                  subtitle={[
                    `${ft('lastGiven')}: ${p.lastGivenAt ? formatDateTime(p.lastGivenAt, lang) : ft('neverGiven')}`,
                    p.minIntervalMinutes != null ? `${ft('minInterval')}: ${formatInterval(p.minIntervalMinutes, units)}` : ft('intervalNotSet'),
                    p.nextAllowedAt && !p.allowedNow ? `${ft('nextAllowed')} ${formatDateTime(p.nextAllowedAt, lang)}` : null,
                  ].filter(Boolean).join('\n')}
                  right={p.allowedNow == null ? <Badge text="PRN" tone="warning" /> : p.allowedNow ? <Badge text={ft('allowedNow')} tone="success" /> : <Badge text="PRN" />} />
              ))}
              <T variant="small" muted>{ft('prnGiveVia')}</T>
              <Button kind="secondary" compact title="eMAR" icon="medkit-outline" onPress={() => router.push('/(staff)/emar')} />
            </Section>
          ) : null}
          <Section title={ft('medHistory')}>
            {timeline.length === 0 ? <Empty text={ft('noMeds')} icon="medkit-outline" /> : timeline.map((e, i) => (
              <Row key={e.task.id} last={i === timeline.length - 1} leading={<Avatar icon="time-outline" />} title={drug(e.order)}
                subtitle={`${formatDateTime(e.at, lang)}${e.task.reasonCode ? ` · ${flowLabel(lang, 'reason_', e.task.reasonCode)}` : ''}`}
                right={<Badge text={ft(STATUS_KEY[e.task.status])} tone={e.task.status === 'scheduled' && e.task.withinWindow === false ? 'warning' : TONE[e.task.status]} />} />
            ))}
          </Section>
        </>
      );
    }}</QueryView>
  );
}
