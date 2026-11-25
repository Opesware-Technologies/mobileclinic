/**
 * Keyboard + safe-area handling for screens with a bottom-anchored composer / action bar (owner fix: input bar under the
 * system navigation bar / home indicator, and hidden by the keyboard on Android edge-to-edge where adjustResize no longer resizes).
 */
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Keyboard, KeyboardAvoidingView, Platform, View, type StyleProp, type ViewStyle } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { space } from './theme';

/** True while the software keyboard is shown. */
export function useKeyboardVisible(): boolean {
  const [shown, setShown] = useState(false);
  useEffect(() => {
    const show = Keyboard.addListener(Platform.OS === 'ios' ? 'keyboardWillShow' : 'keyboardDidShow', () => setShown(true));
    const hide = Keyboard.addListener(Platform.OS === 'ios' ? 'keyboardWillHide' : 'keyboardDidHide', () => setShown(false));
    return () => { show.remove(); hide.remove(); };
  }, []);
  return shown;
}

/**
 * Bottom padding of a bar pinned to the screen edge: the safe-area inset (home indicator, gesture bar, 3-button bar) plus
 * a 12 pt gap; while the keyboard is up the keyboard covers that area, so only the gap remains.
 */
export function bottomBarPadding(insetBottom: number, keyboardShown: boolean): number {
  return keyboardShown ? space.m : Math.max(insetBottom, 0) + space.m;
}
export function useBottomBarPadding(): number {
  const insets = useSafeAreaInsets();
  return bottomBarPadding(insets.bottom, useKeyboardVisible());
}

/** 'padding' on iOS, 'height' on Android (edge-to-edge: the window is not resized for the keyboard). */
export const KAV_BEHAVIOR = Platform.OS === 'ios' ? ('padding' as const) : ('height' as const);

/**
 * KeyboardAvoidingView whose vertical offset is its measured distance from the top of the window (status bar + stack
 * header), so it is correct with opaque Android headers, transparent iOS headers and modals alike.
 */
export function KeyboardFrame({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  const ref = useRef<{ measureInWindow?: (cb: (x: number, y: number) => void) => void } | null>(null);
  const [offset, setOffset] = useState(0);
  return (
    <KeyboardAvoidingView behavior={KAV_BEHAVIOR} keyboardVerticalOffset={offset} style={[{ flex: 1 }, style]}>
      <View ref={ref as never} style={{ flex: 1 }} collapsable={false}
        onLayout={() => ref.current?.measureInWindow?.((_x, y) => { if (Number.isFinite(y) && y >= 0 && y !== offset) setOffset(y); })}>
        {children}
      </View>
    </KeyboardAvoidingView>
  );
}
