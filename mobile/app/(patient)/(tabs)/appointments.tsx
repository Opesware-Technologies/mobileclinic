import { useMemo } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { portalEndpoints } from '../../../src/api/endpoints';
import { useI18n } from '../../../src/i18n';
import { Badge, Row, Screen } from '../../../src/ui/components';
import { PortalPatientPicker, PortalSection } from '../../../src/ui/portal';
import { space } from '../../../src/ui/theme';

const s = (v: unknown) => (v == null ? '' : String(v));

export default function Appointments() {
  const { t } = useI18n();
  const { api } = useApp();
  const pe = useMemo(() => portalEndpoints(api), [api]);
  return (
    <Screen>
      <View style={{ height: space.xl }} />
      <PortalPatientPicker>{(p) => (
        <PortalSection title={t('appointments')} queryKey={['portal', p.id, 'appointments']} fetcher={() => pe.appointments(p.id)}
          render={(a) => <Row key={a.id} title={new Date(s(a.startsAt)).toLocaleString()} subtitle={[s(a.visitType), s(a.providerName)].filter(Boolean).join(' · ')} right={<Badge text={s(a.status)} tone="info" />} />} />
      )}</PortalPatientPicker>
    </Screen>
  );
}
