import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Avatar, Badge, Button, Card, Field, KeyValue, ProblemView, Row, Screen, Section, Segmented, Skeleton, T } from '../../../src/ui/components';
import { useSnackbar } from '../../../src/ui/Snackbar';
import { usePid } from '../../../src/patient/hooks';
import { carePlanEndpoints } from '../../../src/careplans/api';
import { isOpen, xaf, yourDay } from '../../../src/careplans/logic';
import { useCp } from '../../../src/careplans/strings';
import { TrendCard, VisitRow } from '../../../src/careplans/ui';

/** One plan: your day, next visit, tasks, guidance, progress (targets only when verified), visits, payment / manual renewal, leave the plan, chat with the care team. */
export default function MyCarePlan() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { api } = useApp();
  const { s, lang, locale } = useCp();
  const pid = usePid();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const cp = carePlanEndpoints(api);
  const plans = useQuery({ queryKey: ['carePlans', 'mine', pid], queryFn: () => cp.myPlans(pid!), enabled: !!pid });
  const plan = plans.data?.items.find((p) => p.enrolment.id === id);
  const progress = useQuery({ queryKey: ['carePlans', 'progress', id], queryFn: () => cp.myProgress(pid!, id!), enabled: !!pid && !!plan });
  const edu = useQuery({ queryKey: ['carePlans', 'education', id], queryFn: () => cp.education(pid!, id!), enabled: !!pid && !!plan });
  const visits = useQuery({ queryKey: ['carePlans', 'visits', id], queryFn: () => cp.myVisits(pid!, id!), enabled: !!pid && !!plan });
  const [phone, setPhone] = useState('');
  const [provider, setProvider] = useState<'mtn_momo' | 'orange_money'>('mtn_momo');
  const [payKey] = useState(() => `cp-pay-${Date.now()}-${Math.random().toString(36).slice(2)}`);
  const refresh = () => qc.invalidateQueries({ queryKey: ['carePlans'] });
  const pay = useMutation({ mutationFn: () => cp.pay(pid!, plan!.subscription!.id, provider, phone, payKey), onSuccess: () => { snack.show({ text: s('paySent'), tone: 'success' }); refresh(); } });
  const renew = useMutation({ mutationFn: () => cp.renew(pid!, plan!.subscription!.id), onSuccess: () => { snack.show({ text: s('done'), tone: 'success' }); refresh(); } });
  const leave = useMutation({ mutationFn: () => cp.unsubscribe(pid!, plan!.enrolment), onSuccess: () => { snack.show({ text: s('done'), tone: 'success' }); refresh(); router.back(); } });
  const [confirmLeave, setConfirmLeave] = useState(false);
  if (plans.isPending) return <Screen><Skeleton rows={5} /></Screen>;
  if (plans.error || !plan) return <Screen><ProblemView error={plans.error} onRetry={() => plans.refetch()} /></Screen>;
  const e = plan.enrolment;
  const subn = plan.subscription;
  const owes = !!subn && subn.amountXaf !== null && subn.amountXaf > 0 && subn.status !== 'cancelled' && subn.invoiceId !== subn.paidInvoiceId || (!!subn && subn.status === 'pending_payment');
  const p = progress.data;
  return (
    <>
      <Stack.Screen options={{ title: lang === 'fr' ? plan.template.nameFr : plan.template.nameEn }} />
      <Screen onRefresh={refresh} refreshing={false} footer>
        <Card title={s('yourDay')} right={<Badge text={s(`st_${e.status}`)} tone={e.status === 'active' ? 'success' : 'info'} />}>
          <T variant="heading">{yourDay(e.dayRule, lang) ?? '—'}</T>
          <T muted>{plan.nextVisitAt ? `${s('nextVisit')}: ${new Date(plan.nextVisitAt).toLocaleString(locale, { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' })}` : s('noNextVisit')}</T>
        </Card>
        {plan.tasks.length ? <Section title={s('tasks')}>{plan.tasks.map((t, i) => (
          <Row key={`${t.kind}-${i}`} last={i === plan.tasks.length - 1} leading={<Avatar icon={t.kind === 'visit' ? 'calendar-outline' : t.kind === 'refill' ? 'medkit-outline' : t.kind === 'payment' ? 'card-outline' : 'book-outline'} />}
            title={lang === 'fr' ? t.titleFr : t.titleEn} subtitle={t.dueAt ? new Date(t.dueAt).toLocaleDateString(locale, { day: 'numeric', month: 'short' }) : undefined} />
        ))}</Section> : null}
        <Section title={s('chat')}>
          <Row last leading={<Avatar icon="chatbubbles-outline" tone="teal" />} title={s('chat')} subtitle={plan.chatOpen ? undefined : s('chatClosed')} onPress={() => router.push(`/(patient)/care-plans/chat/${e.id}`)} />
        </Section>
        {p ? <>
          <Section title={s('progress')}>
            <KeyValue k={s('attendance')} v={p.attendancePercent === null ? '—' : `${p.attendancePercent}%`} num />
            <KeyValue k={s('refills')} v={p.refillAdherencePercent === null ? '—' : `${p.refillAdherencePercent}%`} num last />
          </Section>
          {p.trends.map((t) => <TrendCard key={t.code} trend={t} />)}
        </> : progress.isPending ? <Skeleton rows={2} /> : null}
        {edu.data?.items.length ? <Section title={s('education')}>{edu.data.items.map((x, i, all) => (
          <Row key={i} last={i === all.length - 1} leading={<Avatar icon="book-outline" />} title={lang === 'fr' ? x.titleFr : x.titleEn} subtitle={(lang === 'fr' ? x.bodyFr : x.bodyEn) ?? undefined} />
        ))}</Section> : null}
        {visits.data?.items.length ? <Section title={s('visits')}>{visits.data.items.slice(-8).map((v, i, all) => <VisitRow key={v.id} v={v} last={i === all.length - 1} />)}</Section> : null}
        {subn && subn.status !== 'cancelled' ? (
          <Card title={xaf(subn.amountXaf, lang) ?? s('free')}>
            {subn.periodEnd && subn.invoiceId === subn.paidInvoiceId ? <T muted>{s('paidUntil', { date: new Date(subn.periodEnd).toLocaleDateString(locale) })}</T> : null}
            <T variant="small" muted>{s('renewHint')}</T>
            {owes && subn.invoiceId !== subn.paidInvoiceId ? <>
              <Segmented label={s('payProvider')} value={provider} onChange={setProvider} options={[{ value: 'mtn_momo', label: 'MTN MoMo' }, { value: 'orange_money', label: 'Orange Money' }]} />
              <Field label={s('payPhone')} value={phone} onChangeText={setPhone} keyboardType="phone-pad" autoComplete="tel" />
              <Button title={s('pay')} icon="card-outline" disabled={phone.trim().length < 6} busy={pay.isPending} onPress={() => pay.mutate()} />
            </> : <Button kind="secondary" title={s('renew')} busy={renew.isPending} onPress={() => renew.mutate()} />}
            {pay.error ? <ProblemView error={pay.error} /> : renew.error ? <ProblemView error={renew.error} /> : null}
          </Card>
        ) : null}
        {isOpen(e) ? (confirmLeave
          ? <Card><T>{s('unsubscribeConfirm')}</T><Button kind="danger" title={s('unsubscribe')} busy={leave.isPending} onPress={() => leave.mutate()} /></Card>
          : <Button kind="tertiary" title={s('unsubscribe')} onPress={() => setConfirmLeave(true)} />) : null}
        {leave.error ? <ProblemView error={leave.error} /> : null}
      </Screen>
    </>
  );
}
