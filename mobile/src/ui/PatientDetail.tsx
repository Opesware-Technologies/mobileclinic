import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { canOpen } from '../auth/roles';
import { useI18n } from '../i18n';
import { Avatar, Badge, Empty, KeyValue, NotAvailable, QueryView, Row, Screen, Section, Skeleton } from './components';
import { PatientBanner } from './PatientBanner';
import { space } from './theme';

type Tab = 'summary' | 'vitals' | 'notes' | 'orders' | 'results' | 'meds' | 'billing';

/** Patient chart: pinned banner + section tabs Summary · Vitals · Notes · Orders · Results · Meds · Billing. */
/** `page` = its own screen with the banner + tabs pinned above the scroll; `inline` = inside the iPad split view. */
export function PatientDetail({ id, page }: { id: string; page?: boolean }) {
  const { t } = useI18n();
  const { ep, user } = useApp();
  const roles = user?.roles ?? [];
  const [tab, setTab] = useState<Tab>('summary');
  const p = useQuery({ queryKey: ['patient', id], queryFn: () => ep.getPatient(id) });
  const enc = useQuery({ queryKey: ['encounters', id], queryFn: () => ep.patientEncounters(id), enabled: tab === 'notes' || tab === 'summary' });
  const vit = useQuery({ queryKey: ['vitals', id], queryFn: () => ep.vitalsHistory(id), enabled: tab === 'vitals' || tab === 'summary' });
  const labs = useQuery({ queryKey: ['labs', id], queryFn: () => ep.labOrdersFor(id), enabled: (tab === 'orders' || tab === 'results') && canOpen(roles, 'labWorklist') });
  const meds = useQuery({ queryKey: ['emar', 'patient', id], queryFn: () => ep.emarFor(id), enabled: tab === 'meds' && canOpen(roles, 'emar') });
  const bills = useQuery({ queryKey: ['invoices', 'patient', id], queryFn: () => ep.invoicesFor(id), enabled: tab === 'billing' });

  const tabs: { value: Tab; label: string }[] = [
    { value: 'summary', label: t('summary') }, { value: 'vitals', label: t('vitals') }, { value: 'notes', label: t('notes') },
    { value: 'orders', label: t('orders') }, { value: 'results', label: t('results') }, { value: 'meds', label: t('meds') }, { value: 'billing', label: t('billing') },
  ];
  const latest = vit.data?.items[0];

  const banner = p.data ? <PatientBanner p={p.data} tabs={tabs} tab={tab} onTab={setTab} /> : p.isPending ? <Skeleton rows={1} /> : <QueryView q={p}>{() => null}</QueryView>;
  const body = (
    <View style={{ gap: space.l }}>
      {page ? null : banner}

      {tab === 'summary' && p.data ? (
        <>
          <Section title={t('summary')}>
            <KeyValue k={t('clinicNumber')} v={p.data.clinicNumber} num />
            <KeyValue k={t('phone')} v={p.data.phone} num />
            <KeyValue k={t('village')} v={p.data.village} />
            <KeyValue k="Chronic" v={(p.data.chronicConditions ?? []).join(', ')} last />
          </Section>
          {latest ? (
            <Section title={`${t('vitals')} · ${new Date(String(latest.recordedAt ?? '')).toLocaleString()}`}>
              {Object.entries(latest.vitals ?? {}).filter(([, x]) => x != null).map(([k, x], i, a) => <KeyValue key={k} k={t(`v_${k}` as never) || k} v={String(x)} num last={i === a.length - 1} />)}
            </Section>
          ) : null}
        </>
      ) : null}

      {tab === 'vitals' ? (
        <Section title={t('vitalsHistory')}>
          <QueryView q={vit}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((v, i) => (
            <Row key={i} last={i === d.items.length - 1} leading={<Avatar icon="pulse-outline" tone="teal" />} title={new Date(String(v.recordedAt ?? '')).toLocaleString()}
              subtitle={Object.entries(v.vitals ?? {}).filter(([, x]) => x != null).map(([k, x]) => `${t(`v_${k}` as never) || k} ${x}`).join(' · ')} />
          ))}</>}</QueryView>
        </Section>
      ) : null}

      {tab === 'notes' ? (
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
                right={o.hasCriticalResult ? <Badge text={t('critical')} tone="danger" /> : <Badge text={String(o.urgency)} />} />
            ))}</>;
          }}</QueryView>
        </Section>
      ) : <NotAvailable what={t('results')} />) : null}

      {tab === 'meds' ? (canOpen(roles, 'emar') ? (
        <Section title={t('meds')}>
          <QueryView q={meds}>{(d) => d.length === 0 ? <Empty text={t('noResults')} /> : <>{d.map((m, i) => (
            <Row key={m.id} last={i === d.length - 1} leading={<Avatar icon="medkit-outline" />} title={new Date(m.scheduledAt).toLocaleString()} subtitle={m.status}
              right={m.withinWindow === false ? <Badge text={t('overdue')} tone="warning" /> : undefined} />
          ))}</>}</QueryView>
        </Section>
      ) : <NotAvailable what={t('meds')} />) : null}

      {tab === 'billing' ? (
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
