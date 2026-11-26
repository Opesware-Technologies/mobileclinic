import Ionicons from '@expo/vector-icons/Ionicons';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useApp } from '../src/AppProvider';
import { ProblemView, Row, Screen, Section, Skeleton, T, Toast } from '../src/ui/components';
import { colors, space } from '../src/ui/theme';
import { facilityLabel } from '../src/shell/api';
import { useFacilityNames } from '../src/shell/hooks';
import { useST } from '../src/shell/strings';

/** Staff facility switcher: names from GET /platform/my-facilities; the choice is the facility context sent with list/dashboard requests. */
export default function Facility() {
  const { t } = useST();
  const { user, facilityId, setFacilityId } = useApp();
  const names = useFacilityNames();
  const qc = useQueryClient();
  const [msg, setMsg] = useState<string | null>(null);
  const allowed = user?.facilityIds ?? [];
  const ids = names.data?.map((f) => f.facilityId) ?? allowed.filter((f) => f !== '*');
  const multi = ids.length > 1 || allowed.includes('*');
  const pick = (id: string | null) => {
    setFacilityId(id);
    qc.invalidateQueries();   // every list and the dashboard refetch for the new facility
    setMsg(t('facilityChanged', { name: facilityLabel(id, names.data, t('allFacilities')) }));
  };
  const check = <Ionicons name="checkmark" size={20} color={colors.tealText} accessibilityLabel="✓" />;
  return (
    <Screen footer>
      <T variant="secondary" muted style={{ marginTop: space.l }}>{t('facilityIntro')}</T>
      {msg ? <Toast text={msg} /> : null}
      {names.isPending ? <Skeleton rows={3} /> : (
        <Section>
          {multi ? <Row title={t('allFacilities')} right={facilityId === null ? check : undefined} onPress={() => pick(null)} /> : null}
          {ids.map((id, i) => (
            <Row key={id} last={i === ids.length - 1} title={facilityLabel(id, names.data, t('allFacilities'))} subtitle={names.data?.find((f) => f.facilityId === id)?.publicCode ?? id}
              right={facilityId === id || (!multi && facilityId === null) ? check : undefined} onPress={() => pick(id)} />
          ))}
        </Section>
      )}
      {names.error ? <ProblemView error={names.error} onRetry={() => names.refetch()} /> : null}
    </Screen>
  );
}
