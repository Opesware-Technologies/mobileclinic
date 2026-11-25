/**
 * Shown above EVERY screen while a demo session is active, so a demo can never be mistaken for a real session.
 * The banner takes the top safe-area inset itself; the screens below it get top inset 0 (the status bar is hidden during a demo).
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { StatusBar } from 'expo-status-bar';
import type { ReactNode } from 'react';
import { StyleSheet, View } from 'react-native';
import { SafeAreaInsetsContext, useSafeAreaInsets } from 'react-native-safe-area-context';
import { T } from '../ui/components';
import { space } from '../ui/theme';

export const DEMO_BANNER = {
  en: 'DEMO — sample data, not real patients',
  fr: 'DÉMO — données fictives, pas de vrais patients',
};

export function DemoBanner({ lang, children }: { lang: 'en' | 'fr'; children: ReactNode }) {
  const insets = useSafeAreaInsets();
  const text = DEMO_BANNER[lang];
  return (
    <View style={{ flex: 1 }}>
      <StatusBar hidden />
      <View testID="demo-banner" style={[s.bar, { paddingTop: insets.top + space.xs }]} accessibilityRole="alert" accessibilityLabel={text}>
        <Ionicons name="flask-outline" size={16} color="#1A1A1A" />
        <T variant="small" style={s.text} numberOfLines={2}>{text}</T>
      </View>
      <SafeAreaInsetsContext.Provider value={{ ...insets, top: 0 }}>
        <View style={{ flex: 1 }}>{children}</View>
      </SafeAreaInsetsContext.Provider>
    </View>
  );
}

const s = StyleSheet.create({
  bar: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: space.xs, paddingBottom: space.xs, paddingHorizontal: space.l, backgroundColor: '#F5B700', minHeight: 28 },
  text: { color: '#1A1A1A', fontWeight: '700', textAlign: 'center', flexShrink: 1 },
});
