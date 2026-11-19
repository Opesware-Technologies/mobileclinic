import { useMemo } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { portalEndpoints } from '../../../src/api/endpoints';
import { useI18n } from '../../../src/i18n';
import { Badge, Row, Screen } from '../../../src/ui/components';
import { PortalPatientPicker, PortalSection } from '../../../src/ui/portal';
import { space } from '../../../src/ui/theme';

const s = (v: unknown) => (v == null ? '' : String(v));

export default function Bills() {
  const { t } = useI18n();
  const { api } = useApp();
  const pe = useMemo(() => portalEndpoints(api), [api]);
  return (
    <Screen>
      <View style={{ height: space.xl }} />
      <PortalPatientPicker>{(p) => (
        <PortalSection title={t('bills')} queryKey={['portal', p.id, 'invoices']} fetcher={() => pe.invoices(p.id)}
          render={(i) => <Row key={i.id} title={s(i.invoiceNumber)} subtitle={`${t('total')}: ${s(i.totalAmount)} · ${t('balance')}: ${s(i.balanceDue)}`}
            right={<Badge text={s(i.status)} tone={Number(i.balanceDue) > 0 ? 'warning' : 'success'} />} />} />
      )}</PortalPatientPicker>
    </Screen>
  );
}
