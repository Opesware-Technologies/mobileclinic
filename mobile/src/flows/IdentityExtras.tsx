import type { Banner } from '../api/endpoints';
import { useI18n } from '../i18n';
import { KeyValue, Section } from '../ui/components';
import { flowLabel, useFt } from './strings';

/** Chart Summary: date of birth (with "approx." when only the year is estimated) and the primary emergency contact (name, relationship, phone). */
export function IdentityExtras({ b }: { b: Banner }) {
  const { lang } = useI18n();
  const ft = useFt();
  const ec = b.primaryEmergencyContact;
  return (
    <Section title={ft('dateOfBirth')}>
      <KeyValue k={ft('dateOfBirth')} v={b.dateOfBirth ? (b.dateOfBirthApproximate ? `${b.dateOfBirth.slice(0, 4)} (${ft('dobApproxShort')})` : b.dateOfBirth) : ft('dobNotRecorded')} num />
      <KeyValue k={ft('emergencyContact')} v={ec ? `${ec.fullName} · ${flowLabel(lang, 'rel_', ec.relationship)} · ${ec.phone}` : ft('noContacts')} last />
    </Section>
  );
}
