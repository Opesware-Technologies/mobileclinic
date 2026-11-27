import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { Avatar, Badge, Button, Empty, ProblemView, Row, Screen, Section, Skeleton } from '../../../src/ui/components';
import { useSnackbar } from '../../../src/ui/Snackbar';
import { usePid } from '../../../src/patient/hooks';
import { carePlanEndpoints, type CatalogueItem } from '../../../src/careplans/api';
import { xaf, yourDay } from '../../../src/careplans/logic';
import { useCp } from '../../../src/careplans/strings';

/** "My care plans": my enrolments (next visit, your day, status) and the plans I may join at my clinic (self-subscription waits for the care team, D5). */
export default function MyCarePlans() {
  const { api } = useApp();
  const { s, lang, locale } = useCp();
  const pid = usePid();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const cp = carePlanEndpoints(api);
  const mine = useQuery({ queryKey: ['carePlans', 'mine', pid], queryFn: () => cp.myPlans(pid!), enabled: !!pid });
  const cat = useQuery({ queryKey: ['carePlans', 'catalogue', pid], queryFn: () => cp.catalogue(pid!), enabled: !!pid });
  const sub = useMutation({ mutationFn: (o: CatalogueItem) => cp.subscribe(pid!, o.offeringId), onSuccess: () => { qc.invalidateQueries({ queryKey: ['carePlans'] }); snack.show({ text: s('subscribed'), tone: 'success' }); } });
  const price = (o: CatalogueItem) => (o.priceXaf ? `${xaf(o.priceXaf, lang)} ${o.billingPeriod === 'quarterly' ? s('perQuarter') : o.billingPeriod === 'programme' ? s('perProgramme') : s('perMonth')}` : s('free'));
  const plans = mine.data?.items ?? [];
  const joined = new Set(plans.filter((p) => !['withdrawn', 'completed', 'discharged', 'declined'].includes(p.enrolment.status)).map((p) => p.template.id));
  return (
    <>
      <Stack.Screen options={{ title: s('myCarePlans') }} />
      <Screen onRefresh={() => { mine.refetch(); cat.refetch(); }} refreshing={false} footer>
        <Section title={s('myCarePlans')}>
          {mine.isPending ? <Skeleton rows={2} /> : mine.error ? <ProblemView error={mine.error} onRetry={() => mine.refetch()} /> : plans.length === 0 ? <Empty text={s('noPlans')} icon="heart-outline" /> : plans.map((p, i) => (
            <Row key={p.enrolment.id} last={i === plans.length - 1} leading={<Avatar icon="heart-outline" tone="teal" />} title={lang === 'fr' ? p.template.nameFr : p.template.nameEn}
              subtitle={[p.nextVisitAt ? `${s('nextVisit')}: ${new Date(p.nextVisitAt).toLocaleString(locale, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}` : s('noNextVisit'), yourDay(p.enrolment.dayRule, lang)].filter(Boolean).join(' · ')}
              right={<Badge text={s(`st_${p.enrolment.status}`)} tone={p.enrolment.status === 'active' ? 'success' : 'info'} />} onPress={() => router.push(`/(patient)/care-plans/${p.enrolment.id}`)} />
          ))}
        </Section>
        <Section title={s('catalogue')}>
          {cat.isPending ? <Skeleton rows={1} /> : cat.error ? <ProblemView error={cat.error} onRetry={() => cat.refetch()} /> : (cat.data?.items ?? []).length === 0 ? <Empty text={s('noCatalogue')} icon="search-outline" /> : cat.data!.items.map((o, i, all) => (
            <Row key={o.offeringId} last={i === all.length - 1} leading={<Avatar icon="add-circle-outline" />} title={lang === 'fr' ? o.nameFr : o.nameEn} subtitle={price(o)}
              right={joined.has(o.templateId) ? undefined : <Button compact kind="secondary" title={s('subscribe')} busy={sub.isPending && sub.variables?.offeringId === o.offeringId} onPress={() => sub.mutate(o)} />} />
          ))}
        </Section>
        {sub.error ? <ProblemView error={sub.error} /> : null}
      </Screen>
    </>
  );
}
