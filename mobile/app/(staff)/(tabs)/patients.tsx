import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Avatar, Badge, Button, Card, Empty, Field, QueryView, Row, Screen, Section, useWide } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { PatientDetail } from '../../../src/ui/PatientDetail';
import { space } from '../../../src/ui/theme';

function useDebounced<T>(v: T, ms: number) {
  const [d, setD] = useState(v);
  useEffect(() => { const h = setTimeout(() => setD(v), ms); return () => clearTimeout(h); }, [v, ms]);
  return d;
}

/** Patient search. iPad: sidebar (tab bar) + list + chart = 3 columns. */
export default function Patients() {
  const { t } = useI18n();
  const { ep, user } = useApp();
  const wide = useWide();
  const [q, setQ] = useState('');
  const [sel, setSel] = useState<string | null>(null);
  const dq = useDebounced(q.trim(), 300);
  const res = useQuery({ queryKey: ['patients', dq], queryFn: () => ep.searchPatients(dq) });
  useEffect(() => { if (wide && !sel && res.data?.items[0]) setSel(res.data.items[0].id); }, [wide, sel, res.data]);

  const list = (
    <View style={{ gap: space.m }}>
      <Field label={t('patients')} placeholder={t('searchPatients')} value={q} onChangeText={setQ} autoCorrect={false} returnKeyType="search" />
      <Section>
        <QueryView q={res}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} icon="search-outline" /> : <>{d.items.map((p, i) => (
          <Row key={p.id} last={i === d.items.length - 1} leading={<Avatar name={p.fullName} />} title={p.fullName} subtitle={`${p.clinicNumber} · ${p.age} · ${p.gender}`}
            right={(p.knownAllergies ?? []).length ? <Badge text={t('allergyLabel')} tone="danger" /> : (wide && sel === p.id ? <Badge text="●" tone="info" /> : undefined)}
            onPress={() => (wide ? setSel(p.id) : router.push(`/(staff)/patient/${p.id}`))} />
        ))}</>}</QueryView>
      </Section>
      {canOpen(user?.roles ?? [], 'patientRegister') ? <Button kind="secondary" icon="person-add-outline" title={t('registerPatient')} onPress={() => router.push('/(staff)/register')} /> : null}
    </View>
  );
  return (
    <RequireScreen id="patients">
      <Screen title={t('patients')}>
        {wide ? (
          <View style={{ flexDirection: 'row', gap: space.xl, alignItems: 'flex-start' }}>
            <View style={{ flex: 2, minWidth: 280 }}>{list}</View>
            <View style={{ flex: 3 }}>{sel ? <PatientDetail id={sel} /> : <Card><Empty text={t('searchPatients')} /></Card>}</View>
          </View>
        ) : list}
      </Screen>
    </RequireScreen>
  );
}
