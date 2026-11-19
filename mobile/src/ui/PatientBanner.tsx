import Ionicons from '@expo/vector-icons/Ionicons';
import { Pressable, ScrollView, View } from 'react-native';
import type { Patient } from '../api/types';
import { useI18n } from '../i18n';
import { T } from './components';
import { colors, MIN_TOUCH, radius, space } from './theme';

type BannerPatient = Pick<Patient, 'fullName' | 'age' | 'gender' | 'clinicNumber' | 'knownAllergies'> & { isolation?: string | null };

/**
 * Navy patient banner pinned on clinical screens: initials, name, age/sex, MRN, allergies chip (red on white), isolation chip,
 * and the chart's section tabs as an underline strip on the banner.
 */
export function PatientBanner<V extends string>({ p, tabs, tab, onTab }: { p: BannerPatient; tabs?: { value: V; label: string }[]; tab?: V; onTab?: (v: V) => void }) {
  const { t } = useI18n();
  const allergies = p.knownAllergies ?? [];
  const initials = p.fullName.split(/\s+/).filter(Boolean).slice(0, 2).map((s) => s[0]!.toUpperCase()).join('');
  return (
    <View style={{ backgroundColor: colors.navy, borderRadius: radius.l, paddingTop: space.l, paddingHorizontal: space.l, overflow: 'hidden', paddingBottom: tabs ? 0 : space.l }}>
      <View accessible accessibilityRole="summary"
        accessibilityLabel={`${p.fullName}, ${p.age}, ${p.gender}, ${t('clinicNumber')} ${p.clinicNumber}. ${allergies.length ? `${t('allergyLabel')}: ${allergies.join(', ')}` : t('noKnownAllergies')}${p.isolation ? `. ${t('isolation')}: ${p.isolation}` : ''}`}>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.m }}>
          <View style={{ width: 48, height: 48, borderRadius: 24, backgroundColor: 'rgba(255,255,255,0.16)', alignItems: 'center', justifyContent: 'center' }}>
            <T variant="heading" style={{ color: colors.white }}>{initials}</T>
          </View>
          <View style={{ flex: 1 }}>
            <T variant="title" numberOfLines={1} style={{ color: colors.white }}>{p.fullName}</T>
            <T variant="secondary" num style={{ color: 'rgba(255,255,255,0.85)' }}>{p.age} · {p.gender} · {p.clinicNumber}</T>
          </View>
        </View>
        <View style={{ flexDirection: 'row', gap: space.s, marginTop: space.m, flexWrap: 'wrap' }}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6, backgroundColor: colors.white, borderRadius: 999, paddingHorizontal: space.s, paddingVertical: 4 }}>
            <Ionicons name={allergies.length ? 'alert-circle' : 'checkmark-circle-outline'} size={16} color={allergies.length ? colors.danger : colors.textMuted} />
            <T variant="small" style={{ color: allergies.length ? colors.danger : colors.textMuted, fontWeight: '700' }}>
              {allergies.length ? `${t('allergyLabel')}: ${allergies.join(', ')}` : t('noKnownAllergies')}
            </T>
          </View>
          {p.isolation ? (
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6, backgroundColor: colors.warningBg, borderRadius: 999, paddingHorizontal: space.s, paddingVertical: 4 }}>
              <Ionicons name="shield-half-outline" size={16} color={colors.warning} />
              <T variant="small" style={{ color: colors.warning, fontWeight: '700' }}>{t('isolation')}: {p.isolation}</T>
            </View>
          ) : null}
        </View>
      </View>
      {tabs && onTab ? (
        <ScrollView horizontal showsHorizontalScrollIndicator={false} accessibilityRole="tablist" style={{ marginTop: space.m, marginHorizontal: -space.xs }} contentContainerStyle={{ gap: space.l, paddingHorizontal: space.xs }}>
          {tabs.map((o) => {
            const on = o.value === tab;
            return (
              <Pressable key={o.value} accessibilityRole="tab" accessibilityState={{ selected: on }} onPress={() => onTab(o.value)}
                style={{ minHeight: MIN_TOUCH, justifyContent: 'center', borderBottomWidth: 3, borderBottomColor: on ? colors.white : 'transparent' }}>
                <T variant="label" style={{ color: on ? colors.white : 'rgba(255,255,255,0.7)' }}>{o.label}</T>
              </Pressable>
            );
          })}
        </ScrollView>
      ) : null}
    </View>
  );
}
