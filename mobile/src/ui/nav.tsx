import Ionicons from '@expo/vector-icons/Ionicons';
import { Platform, useWindowDimensions } from 'react-native';
import type { ReactNode } from 'react';
import { GlassBackground , Screen, ProblemView } from './components';
import { colors, WIDE_BREAKPOINT } from './theme';
import { useApp } from '../AppProvider';
import { canOpen, type ScreenId } from '../auth/roles';
import { ApiProblem } from '../api/problem';

export const stackOptions = {
  headerTintColor: colors.navy,
  headerTitleStyle: { color: colors.text, fontWeight: '600' as const, fontSize: 17 },
  headerLargeTitle: false,
  headerBackButtonDisplayMode: 'minimal' as const,
  headerShadowVisible: false,
  headerTransparent: Platform.OS === 'ios',
  headerBlurEffect: 'systemChromeMaterialLight' as const,
  headerStyle: Platform.OS === 'ios' ? undefined : { backgroundColor: 'rgba(255,255,255,0.96)' },
  contentStyle: { backgroundColor: colors.bg },
};

/** Bottom glass tab bar on phones; a left sidebar on iPad (>= 768 pt) so list + detail sit beside it (3 columns). */
export function useTabOptions() {
  const wide = useWindowDimensions().width >= WIDE_BREAKPOINT;
  return {
    ...tabOptions,
    tabBarPosition: (wide ? 'left' : 'bottom') as 'left' | 'bottom',
    tabBarVariant: (wide ? 'material' : 'uikit') as 'material' | 'uikit',
    tabBarLabelPosition: (wide ? 'below-icon' : undefined) as 'below-icon' | undefined,
    tabBarStyle: wide ? { borderRightColor: colors.hairline, borderRightWidth: 1, backgroundColor: colors.white, width: 96 } : tabOptions.tabBarStyle,
  };
}

export const tabOptions = {
  headerShown: false,
  tabBarActiveTintColor: colors.navy,
  tabBarInactiveTintColor: colors.textMuted,
  tabBarBackground: () => <GlassBackground />,
  tabBarStyle: { borderTopColor: colors.hairline, backgroundColor: 'transparent', minHeight: 56 },
  tabBarLabelStyle: { fontSize: 13, fontWeight: '600' as const },
  tabBarAllowFontScaling: true,
};

export function icon(name: keyof typeof Ionicons.glyphMap) {
  return function TabIcon({ color, size }: { color: unknown; size: number }) { return <Ionicons name={name} color={typeof color === 'string' ? color : undefined} size={size} />; };
}

/** Client-side mirror of the server role check: renders the "not authorised" state instead of calling the endpoint. */
export function RequireScreen({ id, children }: { id: ScreenId | ScreenId[]; children: ReactNode }) {
  const { user } = useApp();
  const ids = Array.isArray(id) ? id : [id];
  if (!user || !ids.some((s) => canOpen(user.roles, s))) {
    return <Screen><ProblemView error={new ApiProblem(403, { status: 403, title: 'Forbidden' })} /></Screen>;
  }
  return <>{children}</>;
}
