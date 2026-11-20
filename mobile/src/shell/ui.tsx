/** Full-screen status page used by maintenance, update and session-expired (icon, title, body, actions). */
import Ionicons from '@expo/vector-icons/Ionicons';
import type { ReactNode } from 'react';
import { View } from 'react-native';
import { Card, Screen, T } from '../ui/components';
import { colors, space } from '../ui/theme';

export function StatusPage({ icon, title, body, children, note }: { icon: keyof typeof Ionicons.glyphMap; title: string; body: string; note?: string | null; children?: ReactNode }) {
  return (
    <Screen footer>
      <View style={{ alignItems: 'center', marginTop: space.xxl * 2, marginBottom: space.xl, gap: space.m }}>
        <Ionicons name={icon} size={56} color={colors.navy} accessibilityElementsHidden importantForAccessibility="no" />
        <T variant="title" accessibilityRole="header" style={{ textAlign: 'center' }}>{title}</T>
        <T variant="secondary" muted style={{ textAlign: 'center', maxWidth: 480 }}>{body}</T>
        {note ? <T variant="small" muted style={{ textAlign: 'center', maxWidth: 480 }}>{note}</T> : null}
      </View>
      {children ? <Card style={{ maxWidth: 480, width: '100%', alignSelf: 'center', gap: space.m }}>{children}</Card> : null}
    </Screen>
  );
}
