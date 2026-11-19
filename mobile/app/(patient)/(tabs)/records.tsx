import * as WebBrowser from 'expo-web-browser';
import { useMemo } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { portalEndpoints } from '../../../src/api/endpoints';
import { verifyUrl } from '../../../src/config';
import { useI18n } from '../../../src/i18n';
import { Badge, Row, Screen } from '../../../src/ui/components';
import { PortalPatientPicker, PortalSection } from '../../../src/ui/portal';
import { space } from '../../../src/ui/theme';

const s = (v: unknown) => (v == null ? '' : String(v));
const d = (v: unknown) => (v ? new Date(String(v)).toLocaleDateString() : '');

/** Released lab results only (the server filters), prescriptions, and issued documents with their verification link. */
export default function Records() {
  const { t } = useI18n();
  const { api } = useApp();
  const pe = useMemo(() => portalEndpoints(api), [api]);
  return (
    <Screen>
      <View style={{ height: space.xl }} />
      <PortalPatientPicker>{(p) => (
        <View style={{ gap: space.m }}>
          <PortalSection title={t('results')} queryKey={['portal', p.id, 'labResults']} fetcher={() => pe.labResults(p.id)}
            render={(r) => <Row key={r.id} title={s(r.testName)} subtitle={`${d(r.releasedAt)} · ${s(r.results)}`} right={r.hasCriticalResult ? <Badge text={t('critical')} tone="danger" /> : undefined} />} />
          <PortalSection title={t('prescriptions')} queryKey={['portal', p.id, 'prescriptions']} fetcher={() => pe.prescriptions(p.id)}
            render={(r) => <Row key={r.id} title={s(r.drugName)} subtitle={[s(r.dose), s(r.frequency), d(r.createdAt)].filter(Boolean).join(' · ')} right={<Badge text={s(r.status)} />} />} />
          <PortalSection title={t('documents')} queryKey={['portal', p.id, 'documents']} fetcher={() => pe.documents(p.id)}
            render={(r) => <Row key={r.id} title={s(r.title)} subtitle={d(r.issuedAt)} onPress={r.verificationCode ? () => WebBrowser.openBrowserAsync(verifyUrl(s(r.verificationCode))) : undefined} />} />
        </View>
      )}</PortalPatientPicker>
    </Screen>
  );
}
