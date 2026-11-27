/** Care-plan building blocks shared by the patient and staff screens: home cards, the non-emergency banner, trend cards and visit rows. */
import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { Avatar, Badge, Card, Grid, Row, Section, Skeleton, Stat, T } from '../ui/components';
import { isUnavailable } from '../ui/patterns';
import { colors, radius, space } from '../ui/theme';
import { carePlanEndpoints, type ChatView, type Trend, type Visit } from './api';
import { band, numericPoints, pick, sparkline, VISIT_TONE, yourDay } from './logic';
import { useCp } from './strings';

/** Roles that work with care plans on the staff side (the server enforces the real rule: care team or admin). */
export const CARE_PLAN_STAFF_ROLES = ['admin', 'clinician', 'triage_nurse'];

/** Mandatory, always visible: the chat is not for emergencies; facility text and emergency number when the facility set them; expected reply time. */
export function NonEmergencyBanner({ view }: { view: ChatView | undefined }) {
  const { s, lang } = useCp();
  const custom = view ? pick(view.bannerEn, view.bannerFr, lang) : null;
  const reply = view ? pick(view.replyTimeEn, view.replyTimeFr, lang) : null;
  return (
    <View accessibilityRole="alert" style={{ backgroundColor: colors.navyTint, borderRadius: radius.l, padding: space.l, gap: space.xs, borderWidth: 1, borderColor: colors.hairline }}>
      <T variant="label">{s('notEmergency')}</T>
      {custom ? <T variant="secondary">{custom}</T> : null}
      {view?.emergencyNumber ? <T variant="label" accessibilityRole="link">{s('emergencyNumber', { n: view.emergencyNumber })}</T> : null}
      {reply ? <T variant="secondary" muted>{s('replyTime', { t: reply })}</T> : null}
    </View>
  );
}

/** One configured check: values over time; a target band only when the clinician verified the template, else "verification required". */
export function TrendCard({ trend }: { trend: Trend }) {
  const { s, lang, locale } = useCp();
  const pts = numericPoints(trend);
  const line = sparkline(trend);
  const b = band(trend);
  const last = trend.points[trend.points.length - 1];
  const label = lang === 'fr' ? trend.labelFr : trend.labelEn;
  return (
    <Card title={label}>
      {trend.points.length === 0 ? <T muted>{s('noValues')}</T> : (
        <View accessible accessibilityLabel={`${label}: ${pts.map((p) => `${p.valueNum}${trend.unit ? ` ${trend.unit}` : ''}`).join(', ')}`}>
          <T variant="heading" num>{last?.valueNum ?? last?.valueText}{trend.unit ? ` ${trend.unit}` : ''}</T>
          <T variant="small" muted>{last ? new Date(last.at).toLocaleDateString(locale, { day: 'numeric', month: 'short' }) : ''}{last?.source === 'patient_reported' ? ` · ${s('patientReported')}` : ''}</T>
          {line.length > 1 ? (
            <View style={{ height: 56, marginTop: space.s, flexDirection: 'row', alignItems: 'flex-end', gap: 4 }} importantForAccessibility="no-hide-descendants">
              {line.map((p, i) => <View key={i} style={{ flex: 1, height: Math.max(4, (1 - p.y) * 52 + 4), backgroundColor: colors.teal, borderRadius: 3, opacity: 0.4 + 0.6 * p.x }} />)}
            </View>
          ) : null}
        </View>
      )}
      {b ? <T variant="small" muted>{`${b.low} – ${b.high}${trend.unit ? ` ${trend.unit}` : ''}${trend.targetNote ? ` · ${trend.targetNote}` : ''}`}</T>
        : <View style={{ marginTop: space.xs }}><Badge text={s('verificationRequired')} tone="warning" /></View>}
    </Card>
  );
}

export function VisitRow({ v, last, onPress }: { v: Visit; last?: boolean; onPress?: () => void }) {
  const { s, locale } = useCp();
  return (
    <Row last={last} leading={<Avatar icon="calendar-outline" />} title={new Date(v.plannedAt).toLocaleString(locale, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}
      subtitle={s('seq', { n: v.seq })} right={<Badge text={s(`v_${v.status}`)} tone={VISIT_TONE[v.status]} />} onPress={onPress} />
  );
}

/** Patient home card: "My care plans" with the next visit and "your day". Hidden when the module is off (404) for the tenant. */
export function CarePlansHomeCard({ patientId }: { patientId: string | null }) {
  const { api } = useApp();
  const { s, lang, locale } = useCp();
  const q = useQuery({ queryKey: ['carePlans', 'mine', patientId], queryFn: () => carePlanEndpoints(api).myPlans(patientId!), enabled: !!patientId, retry: false });
  if (!patientId || (q.error && isUnavailable(q.error)) || q.error) return null;
  const plans = q.data?.items ?? [];
  const first = plans.find((p) => p.enrolment.status === 'active') ?? plans[0];
  return (
    <Section title={s('myCarePlans')}>
      {q.isPending ? <Skeleton rows={1} /> : !first ? (
        <Row last leading={<Avatar icon="heart-outline" />} title={s('findPlan')} subtitle={s('noPlans')} onPress={() => router.push('/(patient)/care-plans')} />
      ) : (
        <Row last leading={<Avatar icon="heart-outline" tone="teal" />} title={lang === 'fr' ? first.template.nameFr : first.template.nameEn}
          subtitle={[first.nextVisitAt ? `${s('nextVisit')}: ${new Date(first.nextVisitAt).toLocaleString(locale, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}` : null,
            yourDay(first.enrolment.dayRule, lang)].filter(Boolean).join(' · ')}
          right={<Badge text={s(`st_${first.enrolment.status}`)} tone={first.enrolment.status === 'active' ? 'success' : 'info'} />} onPress={() => router.push('/(patient)/care-plans')} />
      )}
    </Section>
  );
}

/** Staff home tile: due today / overdue / reviews for the caller's caseload. Hidden for other roles or when the module is off. */
export function CarePlanStaffTile({ roles }: { roles: readonly string[] }) {
  const { api } = useApp();
  const { s } = useCp();
  const allowed = roles.some((r) => CARE_PLAN_STAFF_ROLES.includes(r));
  const q = useQuery({ queryKey: ['carePlans', 'summary'], queryFn: () => carePlanEndpoints(api).summary(), enabled: allowed, retry: false });
  if (!allowed || q.error || !q.data) return null;
  const go = () => router.push('/(staff)/care-plans');
  return (
    <Section title={s('myCarePlanPatients')}>
      <View style={{ padding: space.s }}>
        <Grid>
          <Stat icon="calendar-outline" label={s('dueToday')} value={String(q.data.dueToday)} onPress={go} />
          <Stat icon="alert-circle-outline" label={s('overdue')} value={String(q.data.overdue)} tone={q.data.overdue ? 'warning' : 'neutral'} onPress={go} />
          <Stat icon="clipboard-outline" label={s('reviewsDue')} value={String(q.data.reviewsDue)} onPress={go} />
        </Grid>
      </View>
    </Section>
  );
}
