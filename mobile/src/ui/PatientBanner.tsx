import Ionicons from '@expo/vector-icons/Ionicons';
import { View } from 'react-native';
import type { Patient } from '../api/types';
import { useI18n } from '../i18n';
import { Avatar, T } from './components';
import { colors, radius, shadow, space } from './theme';

/** Pinned on clinical screens once a patient is open: identity, age/sex, MRN, allergies in red. */
export function PatientBanner({ p }: { p: Pick<Patient, 'fullName' | 'age' | 'gender' | 'clinicNumber' | 'knownAllergies'> }) {
  const { t } = useI18n();
  const allergies = p.knownAllergies ?? [];
  return (
    <View style={{ backgroundColor: colors.surface, borderRadius: radius.l, borderWidth: 1, borderColor: colors.hairline, padding: space.l, ...shadow.card }}
      accessible accessibilityRole="summary"
      accessibilityLabel={`${p.fullName}, ${p.age}, ${p.gender}, ${t('clinicNumber')} ${p.clinicNumber}${allergies.length ? `, allergies: ${allergies.join(', ')}` : ''}`}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
        <Avatar name={p.fullName} size={48} />
        <View style={{ flex: 1 }}>
          <T variant="title" numberOfLines={1}>{p.fullName}</T>
          <T variant="secondary" muted num>{p.age} · {p.gender} · {p.clinicNumber}</T>
        </View>
      </View>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, marginTop: space.m, flexWrap: 'wrap' }}>
        {allergies.length ? (
          <>
            <Ionicons name="alert-circle" size={18} color={colors.danger} />
            <T variant="label" style={{ color: colors.danger }}>{t('allergyLabel')}: {allergies.join(', ')}</T>
          </>
        ) : <T variant="secondary" muted>{t('noKnownAllergies')}</T>}
      </View>
    </View>
  );
}
