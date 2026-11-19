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
  const roles = user?.roles ?? [];
  const fullSearch = canOpen(roles, 'patients');
  // roles without the full directory (nurses, pharmacy, lab) search the minimal lookup (name, age, sex, MRN only)
  const res = useQuery({
    queryKey: ['patients', fullSearch ? 'full' : 'lookup', dq],
    queryFn: async () => {
      if (fullSearch) {
        const d = await ep.searchPatients(dq);
        return d.items.map((p) => ({ id: p.id, fullName: p.fullName, mrn: p.clinicNumber, age: p.age, sex: p.gender, allergy: (p.knownAllergies ?? []).length > 0 }));
      }
      const d = await ep.lookupPatients(dq);
      return d.items.map((p) => ({ id: p.patientId, fullName: p.fullName, mrn: p.mrn, age: p.ageYears, sex: p.sex, allergy: false }));
    },
  });
  const selected = sel ?? (wide ? res.data?.[0]?.id ?? null : null);

  const list = (
    <View style={{ gap: space.m }}>
      <Field label={t('patients')} placeholder={t('searchPatients')} value={q} onChangeText={setQ} autoCorrect={false} returnKeyType="search" />
      <Section>
        <QueryView q={res}>{(d) => d.length === 0 ? <Empty text={t('noResults')} icon="search-outline" /> : <>{d.map((p, i) => (
          <Row key={p.id} last={i === d.length - 1} leading={<Avatar name={p.fullName} />} title={p.fullName} subtitle={`${p.mrn} · ${p.age} · ${p.sex}`}
            right={p.allergy ? <Badge text={t('allergyLabel')} tone="danger" /> : (wide && selected === p.id ? <Badge text="●" tone="info" /> : undefined)}
            onPress={() => (wide ? setSel(p.id) : router.push(`/(staff)/patient/${p.id}`))} />
        ))}</>}</QueryView>
      </Section>
      {canOpen(roles, 'wristbandScan') ? <Button kind="secondary" icon="scan-outline" title={t('scanWristband')} onPress={() => router.push('/(staff)/scan')} /> : null}
      {canOpen(roles, 'patientRegister') ? <Button kind="secondary" icon="person-add-outline" title={t('registerPatient')} onPress={() => router.push('/(staff)/register')} /> : null}
    </View>
  );
  return (
    <RequireScreen id={['patients', 'patientLookup']}>
      <Screen title={t('patients')}>
        {wide ? (
          <View style={{ flexDirection: 'row', gap: space.xl, alignItems: 'flex-start' }}>
            <View style={{ flex: 2, minWidth: 280 }}>{list}</View>
            <View style={{ flex: 3 }}>{selected ? <PatientDetail id={selected} /> : <Card><Empty text={t('searchPatients')} /></Card>}</View>
          </View>
        ) : list}
      </Screen>
    </RequireScreen>
  );
}
