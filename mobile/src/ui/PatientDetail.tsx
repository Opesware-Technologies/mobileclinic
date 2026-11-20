import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { canOpen } from '../auth/roles';
import { useI18n } from '../i18n';
import { Avatar, Badge, Empty, KeyValue, NotAvailable, QueryView, ProblemView, Row, Screen, Section, Skeleton } from './components';
import { ApiProblem } from '../api/problem';
import { bannerFrom, PatientBanner } from './PatientBanner';
import { Wristband } from './Wristband';
import { Precautions } from './Precautions';
import { space } from './theme';
import { formatDate } from './format';
import { News2Trend } from '../news2/News2View';
import { bandTone } from '../news2/news2';

type Tab = 'summary' | 'vitals' | 'notes' | 'orders' | 'results' | 'meds' | 'billing';

/** Patient chart: pinned banner + section tabs Summary · Vitals · Notes · Orders · Results · Meds · Billing. */
/** `page` = its own screen with the banner + tabs pinned above the scroll; `inline` = inside the iPad split view. */
export function PatientDetail({ id, page }: { id: string; page?: boolean }) {
  const { t, lang } = useI18n();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const [tab, setTab] = useState<Tab>('summary');
  const full = canOpen(roles, 'patientDetail');
  const p = useQuery({ queryKey: ['patient', id], queryFn: () => ep.getPatient(id), enabled: full });
  const bn = useQuery({ queryKey: ['banner', id], queryFn: () => ep.banner(id), enabled: canOpen(roles, 'patientBanner'), retry: false });
  const enc = useQuery({ queryKey: ['encounters', id], queryFn: () => ep.patientEncounters(id), enabled: full && (tab === 'notes' || tab === 'summary') });
  const vit = useQuery({ queryKey: ['vitals', id], queryFn: () => ep.vitalsHistory(id), enabled: full && (tab === 'vitals' || tab === 'summary') });
  const labs = useQuery({ queryKey: ['labs', id], queryFn: () => ep.labOrdersFor(id), enabled: (tab === 'orders' || tab === 'results') && canOpen(roles, 'labWorklist') });
  const meds = useQuery({ queryKey: ['emar', 'patient', id], queryFn: () => ep.emarFor(id), enabled: tab === 'meds' && canOpen(roles, 'emar') });
  const bills = useQuery({ queryKey: ['invoices', 'patient', id], queryFn: () => ep.invoicesFor(id), enabled: tab === 'billing' && canOpen(roles, 'billing') });

  const tabs: { value: Tab; label: string }[] = [
    { value: 'summary', label: t('summary') }, { value: 'vitals', label: t('vitals') }, { value: 'notes', label: t('notes') },
    { value: 'orders', label: t('orders') }, { value: 'results', label: t('results') }, { value: 'meds', label: t('meds') }, { value: 'billing', label: t('billing') },
  ];
  const latest = vit.data?.items[0];

  // the server banner (isolation, allergies-recorded flag) wins; the full record is the fallback when the banner API is off
  const bp = bn.data ? bannerFrom(bn.data) : p.data;
  const loading = (bn.isPending && bn.fetchStatus !== 'idle') || (p.isPending && p.fetchStatus !== 'idle');
  const banner = bp ? <PatientBanner p={bp} tabs={tabs} tab={tab} onTab={setTab} /> : loading ? <Skeleton rows={1} /> : <ProblemView error={(full ? p.error : null) ?? bn.error} onRetry={() => { p.refetch(); bn.refetch(); }} />;
  const body = (
    <View style={{ gap: space.l }}>
      {page ? null : banner}

      {tab === 'summary' && !p.data && bn.data ? (
        <Section title={t('summary')}>
          <KeyValue k={t('clinicNumber')} v={bn.data.mrn} num />
          <KeyValue k="NHID" v={bn.data.nationalHealthId} num last />
        </Section>
      ) : null}
      {tab === 'summary' && bn.data ? <Precautions patientId={id} /> : null}
      {tab === 'summary' && canOpen(roles, 'wristbandIssue') && bp ? <Wristband patientId={id} /> : null}
      {tab === 'summary' && p.data ? (
        <>
          <Section title={t('summary')}>
            <KeyValue k={t('clinicNumber')} v={p.data.clinicNumber} num />
            <KeyValue k={t('phone')} v={p.data.phone} num />
            <KeyValue k={t('village')} v={p.data.village} />
            <KeyValue k="Chronic" v={(p.data.chronicConditions ?? []).join(', ')} last />
          </Section>
          {latest ? (
            <Section title={`${t('vitals')} · ${formatDate(latest.recordedAt as string | undefined, lang, 'dateTime')}`}>
              {Object.entries(latest.vitals ?? {}).filter(([, x]) => x != null).map(([k, x], i, a) => <KeyValue key={k} k={t(`v_${k}` as never) || k} v={String(x)} num last={i === a.length - 1} />)}
            </Section>
          ) : null}
        </>
      ) : null}

      {!full && (tab === 'vitals' || tab === 'notes') ? <ProblemView error={new ApiProblem(403, { status: 403 })} /> : null}
      {tab === 'billing' && !canOpen(roles, 'billing') ? <ProblemView error={new ApiProblem(403, { status: 403 })} /> : null}
      {full && tab === 'vitals' ? (
        <Section title={t('vitalsHistory')}>
          {vit.data ? <News2Trend items={vit.data.items} /> : null}
          <QueryView q={vit}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((v, i) => (
            <Row key={i} last={i === d.items.length - 1} leading={<Avatar icon="pulse-outline" tone="teal" />} title={formatDate(v.recordedAt as string | undefined, lang, 'dateTime')}
              subtitle={Object.entries(v.vitals ?? {}).filter(([, x]) => x != null).map(([k, x]) => `${t(`v_${k}` as never) || k} ${x}`).join(' · ')}
              right={v.news2?.status === 'computed' ? <Badge text={`NEWS2 ${v.news2.score}`} tone={bandTone(v.news2)} /> : undefined} />
          ))}</>}</QueryView>
        </Section>
      ) : null}

      {full && tab === 'notes' ? (
        <Section title={t('encounters')}>
          <QueryView q={enc}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((e, i) => (
            <Row key={e.id ?? e.date} last={i === d.items.length - 1} leading={<Avatar icon="document-text-outline" />} title={e.primaryDiagnosis || e.chiefComplaint || '—'}
              subtitle={`${e.date} · ${e.clinicianName}`} onPress={() => router.push(`/(staff)/encounter/${e.id}`)} />
          ))}</>}</QueryView>
        </Section>
      ) : null}

      {(tab === 'orders' || tab === 'results') ? (canOpen(roles, 'labWorklist') ? (
        <Section title={tab === 'orders' ? t('orders') : t('results')}>
          <QueryView q={labs}>{(d) => {
            const rows = d.items.filter((o) => (tab === 'results' ? o.status === 'completed' : o.status !== 'completed'));
            return rows.length === 0 ? <Empty text={t('noResults')} /> : <>{rows.map((o, i) => (
              <Row key={o.id} last={i === rows.length - 1} leading={<Avatar icon="flask-outline" />} title={o.testName} subtitle={`${o.accessionNumber ?? ''} · ${o.status}`}
                right={o.hasCriticalResult ? <Badge text={t('critical')} tone="danger" /> : <Badge text={String(o.urgency)} />}
                onPress={() => router.push(`/(staff)/result/${o.id}` as never)} accessibilityLabel={`${t('openResult')}: ${o.testName}`} />
            ))}</>;
          }}</QueryView>
        </Section>
      ) : <NotAvailable what={t('results')} />) : null}

      {tab === 'meds' ? (canOpen(roles, 'emar') ? (
        <Section title={t('meds')}>
          <QueryView q={meds}>{(d) => d.length === 0 ? <Empty text={t('noResults')} /> : <>{d.map((m, i) => (
            <Row key={m.id} last={i === d.length - 1} leading={<Avatar icon="medkit-outline" />} title={formatDate(m.scheduledAt, lang, 'dateTime')} subtitle={m.status}
              right={m.withinWindow === false ? <Badge text={t('overdue')} tone="warning" /> : undefined} />
          ))}</>}</QueryView>
        </Section>
      ) : <NotAvailable what={t('meds')} />) : null}

      {tab === 'billing' && canOpen(roles, 'billing') ? (
        <Section title={t('billing')}>
          <QueryView q={bills}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((b, i) => (
            <Row key={b.id} last={i === d.items.length - 1} leading={<Avatar icon="receipt-outline" />} title={b.invoiceNumber}
              subtitle={`${t('total')} ${b.totalAmount} · ${t('balance')} ${b.balanceDue}`} right={<Badge text={b.status} tone={Number(b.balanceDue) > 0 ? 'warning' : 'success'} />} />
          ))}</>}</QueryView>
        </Section>
      ) : null}
    </View>
  );
  return page ? <Screen stickyHeader={banner}>{body}</Screen> : body;
}
