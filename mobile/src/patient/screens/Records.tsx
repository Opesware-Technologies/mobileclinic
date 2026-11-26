import Ionicons from '@expo/vector-icons/Ionicons';
import { featureOn, type Feature } from '../../api/capabilities';
import { router, useLocalSearchParams } from 'expo-router';
import * as WebBrowser from 'expo-web-browser';
import { useEffect, useState } from 'react';
import { Share, useWindowDimensions, View } from 'react-native';
import { Badge, Button, Card, KeyValue, NotAvailable, ProblemView, Row, Screen, Section, Segmented, Skeleton, T, useWide } from '../../ui/components';
import { colors, space } from '../../ui/theme';
import { date, flagOf, rangeText, verifyLink } from '../format';
import { useDocuments, useImaging, useItem, useMarkSeen, usePrescriptions, useResults } from '../hooks';
import { usePT } from '../strings';
import type { LabResult } from '../types';
import { DetailFrame, DetailHeader, FlagBadge, ListState, QRCode, RxBadge, SelectPrompt, SplitView, type Mode, LeadIcon } from '../ui';

type Tab = 'results' | 'prescriptions' | 'documents';
export const abnormal = (r: LabResult) => r.observations.filter((o) => flagOf(o) !== 'N').length;

export function RecordsScreen() {
  const { t } = usePT();
  const params = useLocalSearchParams<{ tab?: Tab }>();
  // only the record kinds the clinic has switched on (results: diagnostics, prescriptions: orders_medication, documents: governance)
  const all: { value: Tab; label: string; f: Feature }[] = [
    { value: 'results', label: t('results'), f: 'portalResults' }, { value: 'prescriptions', label: t('prescriptions'), f: 'portalPrescriptions' }, { value: 'documents', label: t('documents'), f: 'portalDocuments' },
  ];
  const options = all.filter((o) => featureOn(o.f));
  const [chosen, setTab] = useState<Tab>(params.tab ?? 'results');
  const tab = options.some((o) => o.value === chosen) ? chosen : options[0]?.value;
  if (!tab) return <Screen title={t('records')}><NotAvailable /></Screen>;
  return (
    <Screen title={t('records')}>
      {options.length > 1 ? <Segmented label={t('records')} value={tab} onChange={setTab} options={options.map(({ value, label }) => ({ value, label }))} /> : null}
      {tab === 'results' ? <ResultsList /> : tab === 'prescriptions' ? <PrescriptionsList /> : <DocumentsList />}
    </Screen>
  );
}

export function ResultsList() {
  const { t, lang } = usePT();
  const q = useResults();
  const wide = useWide();
  const [sel, setSel] = useState<string | null>(null);
  const open = (id: string) => (wide ? setSel(id) : router.push(`/(patient)/result/${id}`));
  const cur = sel ?? q.data?.items[0]?.id;
  return (
    <SplitView
      list={<><ListState q={q} empty={t('noResults')} emptyIcon="flask-outline" what={t('results')}>{(items) => (
        <Section>{items.map((r, i) => {
          const n = abnormal(r);
          return (
            <Row key={r.id} title={r.testName} subtitle={`${t('releasedOn')} ${date(r.releasedAt, lang)}`} onPress={() => open(r.id)} last={i === items.length - 1}
              priority={r.hasCriticalResult || r.observations.some((o) => ['HH', 'LL'].includes(flagOf(o))) ? 'critical' : undefined}
              leading={<LeadIcon name="flask-outline" />}
              right={<View style={{ alignItems: 'flex-end', gap: 4 }}>
                {r.seen === false ? <Badge text={t('newBadge')} tone="info" /> : null}
                {n > 0 ? <Badge text={`${n} ${t('outOfRange')}`} tone={r.observations.some((o) => ['HH', 'LL'].includes(flagOf(o))) ? 'danger' : 'warning'} /> : null}
              </View>} />
          );
        })}</Section>
      )}</ListState><ImagingSection /></>}
      detail={cur ? <ResultDetail id={cur} mode="inline" /> : <SelectPrompt />} />
  );
}

export function ResultDetail({ id, mode }: { id: string; mode: Mode }) {
  // below 360 pt the test name takes its own line so value and range never collide
  const narrow = useWindowDimensions().width < 360;
  const { t, lang } = usePT();
  const q = useItem(useResults(), id);
  const r = q.data;
  const seen = useMarkSeen('lab');
  useEffect(() => { if (r && r.seen === false && !seen.isPending) seen.mutate(r.id); }, [r?.id, r?.seen]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!r) return <DetailFrame mode={mode}>{q.isPending ? <Card><Skeleton rows={4} /></Card> : <ProblemView error={q.error ?? new Error(t('noResults'))} onRetry={() => q.refetch()} />}</DetailFrame>;
  const n = abnormal(r);
  return (
    <DetailFrame mode={mode} onRefresh={() => q.refetch()}>
      <DetailHeader overline={t('results')} title={r.testName} subtitle={`${t('releasedOn')} ${date(r.releasedAt, lang)}`} icon="flask"
        chip={<Badge text={n ? `${n} ${t('outOfRange')}` : t('allInRange')} tone={n ? 'warning' : 'success'} />} />
      <Section>
        <View style={{ flexDirection: 'row', paddingVertical: space.s, borderBottomWidth: 1, borderBottomColor: colors.hairline }} importantForAccessibility="no-hide-descendants">
          <T variant="small" muted style={{ flex: 2 }}>{t('test')}</T>
          <T variant="small" muted style={{ flex: 1.3, textAlign: 'right' }}>{t('value')}</T>
          <T variant="small" muted style={{ flex: 1.6, textAlign: 'right' }}>{t('range')}</T>
        </View>
        {r.observations.map((o, i) => {
          const f = flagOf(o);
          const abn = f !== 'N';
          return (
            <View key={i} accessible accessibilityLabel={`${o.name}: ${o.value}${o.unit ? ` ${o.unit}` : ''}. ${t('range')}: ${rangeText(o)}. ${f === 'N' ? t('normal') : f}`}
              style={{ paddingVertical: space.m, borderBottomWidth: i === r.observations.length - 1 ? 0 : 1, borderBottomColor: colors.hairline }}>
              <View style={{ flexDirection: 'row', alignItems: 'center', flexWrap: narrow ? 'wrap' : 'nowrap', columnGap: space.s }}>
                <T style={{ flex: narrow ? undefined : 2, flexBasis: narrow ? '100%' : undefined, fontWeight: '500' }}>{o.name}</T>
                <T num style={{ flex: 1.3, textAlign: 'right', fontWeight: abn ? '700' : '400', color: abn ? (f.length === 2 ? colors.danger : colors.warning) : colors.text }}>
                  {o.value}{o.unit ? ` ${o.unit}` : ''}
                </T>
                <T variant="secondary" muted num style={{ flex: 1.6, textAlign: 'right' }}>{rangeText(o)}</T>
              </View>
              {abn ? <View style={{ marginTop: space.xs }}><FlagBadge flag={f} /></View> : null}
            </View>
          );
        })}
      </Section>
      {r.results && r.observations.length === 0 ? <Card><T>{r.results}</T></Card> : null}
      <Card title={t('whatItMeans')} right={<Ionicons name="chatbubble-ellipses-outline" size={20} color={colors.tealText} />}>
        <T>{r.note || t('resultNoteDefault')}</T>
      </Card>
      <Section><KeyValue k={t('orderedBy')} v={r.orderedBy} /><KeyValue k={t('releasedOn')} v={date(r.releasedAt, lang)} last /></Section>
    </DetailFrame>
  );
}

export function PrescriptionsList() {
  const { t, lang } = usePT();
  const q = usePrescriptions();
  const wide = useWide();
  return (
    <ListState q={q} empty={t('noPrescriptions')} emptyIcon="medkit-outline" what={t('prescriptions')}>{(items) => (
      <View style={wide ? { flexDirection: 'row', flexWrap: 'wrap', gap: space.l } : { gap: space.l }}>
        {items.map((p) => (
          <Card key={p.id} style={wide ? { flexBasis: 360, flexGrow: 1 } : undefined}>
            <View style={{ flexDirection: 'row', gap: space.m, alignItems: 'flex-start' }}>
              <LeadIcon name="medkit-outline" />
              <View style={{ flex: 1 }}>
                <T variant="heading">{p.drugName}</T>
                <T variant="secondary" muted>{[p.dose, p.frequency].filter(Boolean).join(' · ')}</T>
              </View>
              <RxBadge status={p.status} />
            </View>
            <View style={{ marginTop: space.s }}>
              <KeyValue k={t('duration')} v={p.duration} />
              {p.instructions ? <KeyValue k={t('instructions')} v={p.instructions} /> : null}
              <KeyValue k={t('prescriber')} v={`${p.prescriber ?? '—'} · ${date(p.createdAt, lang)}`} />
              <KeyValue k={t('refills')} v={p.refillsRemaining ?? null} num last />
            </View>
          </Card>
        ))}
      </View>
    )}</ListState>
  );
}

export function DocumentsList() {
  const { t, lang } = usePT();
  const q = useDocuments();
  const wide = useWide();
  const [sel, setSel] = useState<string | null>(null);
  const open = (id: string) => (wide ? setSel(id) : router.push(`/(patient)/document/${id}`));
  const cur = sel ?? q.data?.items[0]?.id;
  return (
    <SplitView
      list={<ListState q={q} empty={t('noDocuments')} emptyIcon="document-text-outline" what={t('documents')}>{(items) => (
        <Section>{items.map((d, i) => (
          <Row key={d.id} title={d.title} subtitle={`${d.kind ? `${d.kind} · ` : ''}${date(d.issuedAt, lang)}`} onPress={() => open(d.id)} last={i === items.length - 1}
            leading={<LeadIcon name="document-text-outline" />} right={<Ionicons name="qr-code-outline" size={20} color={colors.textMuted} accessibilityLabel={t('verification')} />} />
        ))}</Section>
      )}</ListState>}
      detail={cur ? <DocumentDetail id={cur} mode="inline" /> : <SelectPrompt />} />
  );
}

export function DocumentDetail({ id, mode }: { id: string; mode: Mode }) {
  const { t, lang } = usePT();
  const q = useItem(useDocuments(), id);
  const d = q.data;
  if (!d) return <DetailFrame mode={mode}>{q.isPending ? <Card><Skeleton rows={4} /></Card> : <ProblemView error={q.error ?? new Error(t('noDocuments'))} onRetry={() => q.refetch()} />}</DetailFrame>;
  const link = verifyLink(d.verificationCode);
  const actions = (
    <>
      <Button kind="secondary" title={t('share')} icon="share-outline" onPress={() => Share.share({ message: `${d.title} — ${link}`, url: link }).catch(() => undefined)} style={{ flex: 1 }} />
      <Button title={t('verifyShort')} accessibilityHint={t('openVerify')} icon="shield-checkmark-outline" onPress={() => WebBrowser.openBrowserAsync(link).catch(() => undefined)} style={{ flex: 1.4 }} />
    </>
  );
  return (
    <DetailFrame mode={mode} actions={actions} onRefresh={() => q.refetch()}>
      <DetailHeader overline={d.kind ?? t('documents')} title={d.title} subtitle={date(d.issuedAt, lang)} icon="document-text" />
      <Card title={t('verification')} right={<Badge text="medicabria.com" tone="success" />}>
        <QRCode value={link} label={`${t('verification')} QR: ${link}`} />
        <T variant="small" muted style={{ textAlign: 'center', marginTop: space.m }}>{t('verificationCode')}</T>
        <T selectable variant="title" num style={{ textAlign: 'center', letterSpacing: 2, color: colors.navy }}>
          {d.verificationCode}
        </T>
        <T selectable variant="secondary" style={{ textAlign: 'center', color: colors.tealText, marginTop: space.xs }} accessibilityRole="link">{link}</T>
        <T variant="small" muted style={{ textAlign: 'center', marginTop: space.m }}>{t('verifyHelp')}</T>
      </Card>
      <Section><KeyValue k={t('issuedBy')} v={d.issuedBy} /><KeyValue k={t('issued')} v={date(d.issuedAt, lang)} last /></Section>
    </DetailFrame>
  );
}

/** Signed imaging reports (released-only on the server). Shown under lab results; hidden while empty or unavailable. */
export function ImagingSection() {
  const { t, lang } = usePT();
  const q = useImaging();
  const items = q.data?.items ?? [];
  const seen = useMarkSeen('imaging');
  // imaging reports are shown in full here, so being listed counts as opened
  useEffect(() => { items.filter((x) => x.seen === false).forEach((x) => seen.mutate(x.id)); }, [items.map((x) => `${x.id}${x.seen}`).join()]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!items.length) return null;
  return (
    <Section title={t('imaging')}>
      {items.map((x, i) => (
        <View key={x.id} style={{ paddingVertical: space.m, gap: space.xs, borderBottomWidth: i === items.length - 1 ? 0 : 1, borderBottomColor: colors.hairline }}
          accessible accessibilityLabel={`${x.studyType}, ${date(x.signedAt, lang)}. ${x.interpretation ?? ''}`}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
            <LeadIcon name="scan-outline" />
            <View style={{ flex: 1 }}>
              <T style={{ fontWeight: '500' }}>{x.studyType}{x.bodyPart && !x.studyType.includes(x.bodyPart) ? ` · ${x.bodyPart}` : ''}</T>
              <T variant="secondary" muted>{date(x.signedAt, lang)}</T>
            </View>
            {x.seen === false ? <Badge text={t('newBadge')} tone="info" /> : null}
          </View>
          {x.findings ? <T variant="secondary"><T variant="secondary" style={{ fontWeight: '600' }}>{t('findings')}: </T>{x.findings}</T> : null}
          {x.interpretation ? <T variant="secondary"><T variant="secondary" style={{ fontWeight: '600' }}>{t('interpretation')}: </T>{x.interpretation}</T> : null}
        </View>
      ))}
    </Section>
  );
}
