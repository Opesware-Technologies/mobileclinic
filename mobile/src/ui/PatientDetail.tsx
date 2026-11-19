import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { useI18n } from '../i18n';
import { Badge, Card, Empty, QueryView, Row, T } from './components';
import { space } from './theme';

export function PatientDetail({ id }: { id: string }) {
  const { t } = useI18n();
  const { ep } = useApp();
  const p = useQuery({ queryKey: ['patient', id], queryFn: () => ep.getPatient(id) });
  const enc = useQuery({ queryKey: ['encounters', id], queryFn: () => ep.patientEncounters(id) });
  const vit = useQuery({ queryKey: ['vitals', id], queryFn: () => ep.vitalsHistory(id) });
  return (
    <View style={{ gap: space.m }}>
      <QueryView q={p}>{(pt) => (
        <Card title={pt.fullName}>
          <T muted>{t('clinicNumber')}: {pt.clinicNumber} · {t('age')}: {pt.age} · {t('gender')}: {pt.gender}</T>
          <T muted>{pt.village}{pt.phone ? ` · ${pt.phone}` : ''}</T>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.xs, marginTop: space.s }}>
            {(pt.knownAllergies ?? []).map((a) => <Badge key={a} text={a} tone="danger" />)}
            {(pt.chronicConditions ?? []).map((c) => <Badge key={c} text={c} tone="info" />)}
          </View>
        </Card>
      )}</QueryView>
      <Card title={t('encounters')}>
        <QueryView q={enc}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((e) => (
          <Row key={e.id ?? e.date} title={e.primaryDiagnosis || e.chiefComplaint || "—"} subtitle={`${e.date} · ${e.clinicianName}`} onPress={() => router.push(`/(staff)/encounter/${e.id}`)} />
        ))}</>}</QueryView>
      </Card>
      <Card title={t('vitalsHistory')}>
        <QueryView q={vit}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((v, i) => (
          <Row key={i} title={new Date(String(v.recordedAt ?? '')).toLocaleString()} subtitle={Object.entries(v.vitals ?? {}).filter(([, x]) => x !== null && x !== undefined).map(([k, x]) => `${t(`v_${k}` as never) || k} ${x}`).join(' · ')} />
        ))}</>}</QueryView>
      </Card>
    </View>
  );
}
