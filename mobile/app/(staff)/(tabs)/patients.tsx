import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { canOpen } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Button, Card, Empty, Field, QueryView, Row, Screen, useWide } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { PatientDetail } from '../../../src/ui/PatientDetail';
import { space } from '../../../src/ui/theme';

function useDebounced<T>(v: T, ms: number) {
  const [d, setD] = useState(v);
  useEffect(() => { const h = setTimeout(() => setD(v), ms); return () => clearTimeout(h); }, [v, ms]);
  return d;
}

/** Patient search; on tablets (>= 768 pt) a two-column split view with the selected patient on the right. */
export default function Patients() {
  const { t } = useI18n();
  const { ep, user } = useApp();
  const wide = useWide();
  const [q, setQ] = useState('');
  const [sel, setSel] = useState<string | null>(null);
  const dq = useDebounced(q.trim(), 300);
  const res = useQuery({ queryKey: ['patients', dq], queryFn: () => ep.searchPatients(dq) });

  const list = (
    <Card>
      <Field label={t('patients')} placeholder={t('searchPatients')} value={q} onChangeText={setQ} autoCorrect={false} returnKeyType="search" />
      {canOpen(user?.roles ?? [], 'patientRegister') ? <Button kind="secondary" title={t('registerPatient')} onPress={() => router.push('/(staff)/register')} style={{ marginBottom: space.s }} /> : null}
      <QueryView q={res}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((p) => (
        <Row key={p.id} title={p.fullName} subtitle={`${p.clinicNumber} · ${p.age} · ${p.village}`}
          onPress={() => (wide ? setSel(p.id) : router.push(`/(staff)/patient/${p.id}`))} />
      ))}</>}</QueryView>
    </Card>
  );
  return (
    <RequireScreen id="patients">
      <Screen>
        <View style={{ height: space.xl }} />
        {wide ? (
          <View style={{ flexDirection: 'row', gap: space.l, alignItems: 'flex-start' }}>
            <View style={{ flex: 2 }}>{list}</View>
            <View style={{ flex: 3 }}>{sel ? <PatientDetail id={sel} /> : <Card><Empty text={t('searchPatients')} /></Card>}</View>
          </View>
        ) : list}
      </Screen>
    </RequireScreen>
  );
}
