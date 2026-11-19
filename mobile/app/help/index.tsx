import { router } from 'expo-router';
import { useState } from 'react';
import { Linking, Pressable, View } from 'react-native';
import Ionicons from '@expo/vector-icons/Ionicons';
import { Avatar, Row, Screen, Section, T } from '../../src/ui/components';
import { colors, space } from '../../src/ui/theme';
import { useAudience } from '../../src/shell/hooks';
import { useST, type ShellKey } from '../../src/shell/strings';
import { SUPPORT_EMAIL, SUPPORT_PHONE } from '../../src/shell/support';

const FAQ: Record<'staff' | 'patient', [ShellKey, ShellKey][]> = {
  staff: [['faq_staff_q1', 'faq_staff_a1'], ['faq_staff_q2', 'faq_staff_a2'], ['faq_staff_q3', 'faq_staff_a3']],
  patient: [['faq_pat_q1', 'faq_pat_a1'], ['faq_pat_q2', 'faq_pat_a2'], ['faq_pat_q3', 'faq_pat_a3']],
};

/** Help & support: FAQ for the user's audience, contact, report a problem, licences. Reachable signed out too (maintenance, update). */
export default function Help() {
  const { t } = useST();
  const audience = useAudience() ?? 'staff';
  const [open, setOpen] = useState<number | null>(null);
  return (
    <Screen footer>
      <Section title={t('faq')}>
        {FAQ[audience].map(([q, a], i) => (
          <Pressable key={q} accessibilityRole="button" accessibilityState={{ expanded: open === i }} onPress={() => setOpen(open === i ? null : i)}
            style={{ paddingVertical: space.m, borderBottomWidth: i === 2 ? 0 : 1, borderBottomColor: colors.hairline }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, minHeight: 28 }}>
              <T style={{ flex: 1, fontWeight: '600' }}>{t(q)}</T>
              <Ionicons name={open === i ? 'chevron-up' : 'chevron-down'} size={18} color={colors.textMuted} />
            </View>
            {open === i ? <T variant="secondary" muted style={{ marginTop: space.s }}>{t(a)}</T> : null}
          </Pressable>
        ))}
      </Section>
      <Section title={t('contactClinic')}>
        {SUPPORT_PHONE ? <Row leading={<Avatar icon="call-outline" />} title={t('callClinic')} subtitle={SUPPORT_PHONE} onPress={() => { Linking.openURL(`tel:${SUPPORT_PHONE}`).catch(() => undefined); }} /> : null}
        <Row leading={<Avatar icon="mail-outline" />} title={t('emailClinic')} subtitle={SUPPORT_EMAIL} onPress={() => { Linking.openURL(`mailto:${SUPPORT_EMAIL}`).catch(() => undefined); }} />
        <Row last leading={<Avatar icon="bug-outline" />} title={t('reportProblem')} onPress={() => router.push('/help/report')} />
      </Section>
      <Section>
        <Row last leading={<Avatar icon="document-text-outline" />} title={t('licences')} onPress={() => router.push('/help/licences')} />
      </Section>
    </Screen>
  );
}
