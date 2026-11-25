import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen, ROLE_LABELS, primaryRole } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { flowText } from '../../../src/flows/strings';
import { Avatar, Row, Screen, Section } from '../../../src/ui/components';
import { headerFacility } from '../../../src/shell/api';
import { useFacilityNames } from '../../../src/shell/hooks';
import { useST } from '../../../src/shell/strings';
import { achText } from '../../../src/achievements/strings';
import { shiftText } from '../../../src/shifts/strings';
import { staffText } from '../../../src/staff/strings';
import { cpText } from '../../../src/careplans/strings';
import { CARE_PLAN_STAFF_ROLES } from '../../../src/careplans/ui';

export default function More() {
  const { t, lang } = useI18n();
  const { user, facilityId } = useApp();
  const st = useST().t;
  const names = useFacilityNames();
  const fac = headerFacility(facilityId, user?.facilityIds ?? [], names.data);
  const roles = user?.roles ?? [];
  const role = primaryRole(roles);
  return (
    <Screen title={t('me')} footer>
      <Section>
        <Row last leading={<Avatar name={user?.name} size={48} />} title={user?.name ?? ''} subtitle={`${t('signedInAs')} ${user?.username ?? ''}${role ? ` · ${ROLE_LABELS[role][lang]}` : ''}`} />
      </Section>
      <Section>
        <Row leading={<Avatar icon="calendar-outline" />} title={shiftText(lang, 'myShifts')} onPress={() => router.push('/(staff)/shifts')} />
        {roles.some((r) => CARE_PLAN_STAFF_ROLES.includes(r)) ? <Row leading={<Avatar icon="heart-outline" />} title={cpText(lang, 'myCarePlanPatients')} onPress={() => router.push('/(staff)/care-plans')} /> : null}
        <Row leading={<Avatar icon="id-card-outline" />} title={staffText(lang, 'sp_myProfile')} onPress={() => router.push('/(staff)/profile')} />
        <Row leading={<Avatar icon="business-outline" />} title={st('facilityTitle')} subtitle={fac ?? st('allFacilities')} onPress={() => router.push('/facility')} />
        {canOpen(roles, 'handover') ? <Row leading={<Avatar icon="swap-horizontal-outline" />} title={flowText(lang, 'handovers')} onPress={() => router.push('/(staff)/handovers')} /> : null}
        {canOpen(roles, 'achievements') ? <Row leading={<Avatar icon="ribbon-outline" />} title={achText(lang, 'title')} onPress={() => router.push('/(staff)/achievements')} /> : null}
        <Row leading={<Avatar icon="notifications-outline" />} title={t('notifications')} onPress={() => router.push('/(staff)/notifications')} />
        {canOpen(roles, 'verifyDocument') ? <Row leading={<Avatar icon="qr-code-outline" />} title={t('verifyDocument')} onPress={() => router.push('/verify')} /> : null}
        <Row last leading={<Avatar icon="sync-outline" />} title={t('sync')} onPress={() => router.push('/sync')} />
      </Section>
      <Section>
        <Row leading={<Avatar icon="settings-outline" />} title={t('settings')} onPress={() => router.push('/settings')} />
        <Row leading={<Avatar icon="help-circle-outline" />} title={st('help')} onPress={() => router.push('/help')} />
        <Row last leading={<Avatar icon="information-circle-outline" />} title={t('about')} onPress={() => router.push('/about')} />
      </Section>
    </Screen>
  );
}
