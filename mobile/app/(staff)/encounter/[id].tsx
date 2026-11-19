import { useQuery } from '@tanstack/react-query';
import { useLocalSearchParams } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { useI18n } from '../../../src/i18n';
import { Card, KeyValue, QueryView, Screen, Section, T, useWide } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { space } from '../../../src/ui/theme';

function Field({ label, value }: { label: string; value?: string | null }) {
  if (!value) return null;
  return <View style={{ marginBottom: space.m }}><T variant="label">{label}</T><T>{value}</T></View>;
}

export default function EncounterScreen() {
  const { t } = useI18n();
  const { ep } = useApp();
  const wide = useWide();
  const { id } = useLocalSearchParams<{ id: string }>();
  const q = useQuery({ queryKey: ['encounter', id], queryFn: () => ep.getEncounter(String(id)) });
  return (
    <RequireScreen id="encounter">
      <Screen>
        <QueryView q={q}>{(e) => (
          <View style={{ flexDirection: wide ? 'row' : 'column', gap: space.m, alignItems: 'flex-start' }}>
            <Card title={`${e.patientName} · ${e.date}`} style={{ flex: 2, width: '100%' }}>
              <T muted style={{ marginBottom: space.m }}>{e.clinicNumber} · {e.clinicianName}</T>
              <Field label={t('chiefComplaint')} value={e.chiefComplaint} />
              <Field label={t('examination')} value={e.examinationNotes} />
              <Field label={t('diagnosis')} value={[e.primaryDiagnosis, e.secondaryDiagnosis].filter(Boolean).join(' · ')} />
              <Field label={t('followUp')} value={e.followUpRequired ? [e.followUpDate, e.followUpReason].filter(Boolean).join(' · ') : null} />
              <Field label={t('notes')} value={e.encounterNotes} />
            </Card>
            <View style={{ flex: 1, width: '100%' }}>
              <Section title={t('vitals')}>
                {Object.entries((e.vitals ?? {}) as Record<string, unknown>).filter(([, v]) => v != null).map(([k, v], i, a) => (
                  <KeyValue key={k} k={t(`v_${k}` as never) || k} v={String(v)} num last={i === a.length - 1} />
                ))}
              </Section>
            </View>
          </View>
        )}</QueryView>
      </Screen>
    </RequireScreen>
  );
}
