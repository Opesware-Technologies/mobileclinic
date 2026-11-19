import Ionicons from '@expo/vector-icons/Ionicons';
import { Platform } from 'react-native';
import type { ReactNode } from 'react';
import { GlassBackground } from './components';
import { colors } from './theme';
import { useApp } from '../AppProvider';
import { canOpen, type ScreenId } from '../auth/roles';
import { Screen, ProblemView } from './components';
import { ApiProblem } from '../api/problem';

export const stackOptions = {
  headerTintColor: colors.navy,
  headerTitleStyle: { color: colors.text, fontWeight: '600' as const },
  headerShadowVisible: false,
  headerTransparent: Platform.OS === 'ios',
  headerBlurEffect: 'systemChromeMaterialLight' as const,
  headerStyle: Platform.OS === 'ios' ? undefined : { backgroundColor: 'rgba(255,255,255,0.96)' },
  contentStyle: { backgroundColor: colors.bg },
};

export const tabOptions = {
  headerShown: false,
  tabBarActiveTintColor: colors.navy,
  tabBarInactiveTintColor: colors.textMuted,
  tabBarBackground: () => <GlassBackground />,
  tabBarStyle: { borderTopColor: colors.hairline, backgroundColor: 'transparent', minHeight: 56 },
  tabBarLabelStyle: { fontSize: 12, fontWeight: '600' as const },
  tabBarAllowFontScaling: true,
};

export function icon(name: keyof typeof Ionicons.glyphMap) {
  return function TabIcon({ color, size }: { color: unknown; size: number }) { return <Ionicons name={name} color={typeof color === 'string' ? color : undefined} size={size} />; };
}

/** Client-side mirror of the server role check: renders the "not authorised" state instead of calling the endpoint. */
export function RequireScreen({ id, children }: { id: ScreenId; children: ReactNode }) {
  const { user } = useApp();
  if (!user || !canOpen(user.roles, id)) {
    return <Screen><ProblemView error={new ApiProblem(403, { status: 403, title: 'Forbidden' })} /></Screen>;
  }
  return <>{children}</>;
}
