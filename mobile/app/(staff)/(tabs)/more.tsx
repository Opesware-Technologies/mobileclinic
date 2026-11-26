import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canOpen, ROLE_LABELS, primaryRole } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { flowText } from '../../../src/flows/strings';
import { useNt } from '../../../src/notifications/strings';
import { Avatar, Row, Screen, Section } from '../../../src/ui/components';
import { headerFacility } from '../../../src/shell/api';
import { useFacilityNames } from '../../../src/shell/hooks';
import { useST } from '../../../src/shell/strings';
import { achText } from '../../../src/achievements/strings';
import { shiftText } from '../../../src/shifts/strings';
import { staffText } from '../../../src/staff/strings';
import { cpText } from '../../../src/careplans/strings';
import { CARE_PLAN_STAFF_ROLES } from '../../../src/careplans/ui';

type Item = { key: string; icon: Parameters<typeof Avatar>[0]['icon']; title: string; subtitle?: string; to: string; show?: boolean };
function Group({ title, items }: { title: string; items: Item[] }) {
  const shown = items.filter((x) => x.show !== false);
  if (!shown.length) return null;
  return <Section title={title}>{shown.map((x, i) => <Row key={x.key} last={i === shown.length - 1} leading={<Avatar icon={x.icon} />} title={x.title} subtitle={x.subtitle} onPress={() => router.push(x.to as never)} />)}</Section>;
}

/** "Me" (More): grouped sections, no drawer. Notifications open from the header bell. */
export default function More() {
  const { t, lang } = useI18n();
  const { n } = useNt();
  const { user, facilityId } = useApp();
  const st = useST().t;
  const names = useFacilityNames();
  const fac = headerFacility(facilityId, user?.facilityIds ?? [], names.data);
  const roles = user?.roles ?? [];
  const role = primaryRole(roles);
  return (
    <Screen title={t('me')} footer>
      <Section>
        <Row last leading={<Avatar name={user?.name} size={48} />} title={user?.name ?? ''} subtitle={`${t('signedInAs')} ${user?.username ?? ''}${role ? ` · ${ROLE_LABELS[role][lang]}` : ''}`}
          onPress={() => router.push('/(staff)/profile')} />
      </Section>
      <Group title={n('grpMyWork')} items={[
        { key: 'shifts', icon: 'calendar-outline', title: shiftText(lang, 'myShifts'), to: '/(staff)/shifts' },
        { key: 'handovers', icon: 'swap-horizontal-outline', title: flowText(lang, 'handovers'), to: '/(staff)/handovers', show: canOpen(roles, 'handover') },
        { key: 'care-plans', icon: 'heart-outline', title: cpText(lang, 'myCarePlanPatients'), to: '/(staff)/care-plans', show: roles.some((r) => CARE_PLAN_STAFF_ROLES.includes(r)) },
        { key: 'achievements', icon: 'ribbon-outline', title: achText(lang, 'title'), to: '/(staff)/achievements', show: canOpen(roles, 'achievements') },
        { key: 'sync', icon: 'sync-outline', title: t('sync'), to: '/sync' },
      ]} />
      <Group title={n('grpClinical')} items={[
        { key: 'register', icon: 'person-add-outline', title: t('registerPatient'), to: '/(staff)/register', show: canOpen(roles, 'patientRegister') },
        { key: 'scan', icon: 'scan-outline', title: t('scanWristband'), to: '/(staff)/scan', show: canOpen(roles, 'wristbandScan') },
        { key: 'nfc', icon: 'radio-outline', title: t('nfcTap'), to: '/(staff)/nfc', show: canOpen(roles, 'nfcTap') },
        { key: 'verify', icon: 'qr-code-outline', title: t('verifyDocument'), to: '/verify', show: canOpen(roles, 'verifyDocument') },
      ]} />
      <Group title={n('grpAccount')} items={[
        { key: 'profile', icon: 'id-card-outline', title: staffText(lang, 'sp_myProfile'), to: '/(staff)/profile' },
        { key: 'facility', icon: 'business-outline', title: st('facilityTitle'), subtitle: fac ?? st('allFacilities'), to: '/facility' },
        { key: 'settings', icon: 'settings-outline', title: t('settings'), to: '/settings' },
        { key: 'help', icon: 'help-circle-outline', title: st('help'), to: '/help' },
        { key: 'about', icon: 'information-circle-outline', title: t('about'), to: '/about' },
      ]} />
    </Screen>
  );
}
