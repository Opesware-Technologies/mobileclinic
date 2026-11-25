/**
 * Header bell: the single entry point to in-app notifications. Tab layouts provide it through HeaderAccessory; Screen
 * (large title row) and Hero (top row) render it top-right, so every main tab screen gets it without per-screen wiring.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { Pressable, View } from 'react-native';
import { T } from '../ui/components';
import { colors, MIN_TOUCH, radius } from '../ui/theme';
import { useI18n } from '../i18n';
import { badgeText } from './logic';
import { bellLabel, notifText } from './strings';

export { HeaderAccessory, useHeaderAccessory } from '../ui/headerAccessory';

/** 44 x 44 pt bell with an unread badge ("9+" cap). Announced as "Notifications, 3 unread". */
export function NotificationBell({ count, onPress, onNavy }: { count: number; onPress: () => void; onNavy?: boolean }) {
  const { lang } = useI18n();
  const b = badgeText(count);
  return (
    <Pressable accessibilityRole="button" accessibilityLabel={bellLabel(lang, count)} accessibilityHint={notifText(lang, 'bellHint')} onPress={onPress} hitSlop={4}
      testID="header-bell"
      style={({ pressed }) => ({ minWidth: MIN_TOUCH, minHeight: MIN_TOUCH, alignItems: 'center', justifyContent: 'center', borderRadius: radius.pill, opacity: pressed ? 0.7 : 1 })}>
      <Ionicons name={count > 0 ? 'notifications' : 'notifications-outline'} size={24} color={onNavy ? colors.white : colors.navy} />
      {b ? (
        <View accessibilityElementsHidden importantForAccessibility="no-hide-descendants"
          style={{ position: 'absolute', top: 4, right: 2, minWidth: 18, height: 18, paddingHorizontal: 4, borderRadius: 9, backgroundColor: colors.danger, alignItems: 'center', justifyContent: 'center', borderWidth: 1.5, borderColor: onNavy ? colors.navy : colors.white }}>
          <T variant="small" maxFontSizeMultiplier={1.2} numberOfLines={1} style={{ color: colors.white, fontSize: 11, lineHeight: 14, fontWeight: '700' }}>{b}</T>
        </View>
      ) : null}
    </Pressable>
  );
}
