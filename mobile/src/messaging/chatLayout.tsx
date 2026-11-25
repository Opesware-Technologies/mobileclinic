/**
 * Chat screen frame (Health Chat thread and any screen with a bottom-pinned message composer).
 *
 * Why this exists (owner bug, APK build 5): Expo SDK 58 runs Android edge-to-edge, so the app draws under the navigation bar and the
 * window is NOT resized when the keyboard opens (adjustResize no longer shrinks an edge-to-edge window). The old composer had neither the
 * bottom safe-area inset nor any keyboard handling, so it sat under the 3-button / gesture bar and the keyboard covered it.
 *
 * ChatFrame measures how much of itself the keyboard actually covers (keyboard top vs. the frame's bottom in window coordinates) and pads
 * by exactly that. If the OS does resize the window (iOS never does; Android with a resizing window does), the overlap is 0, so the same
 * code is correct with or without `softwareKeyboardLayoutMode: 'resize'`, edge-to-edge on or off: no KeyboardAvoidingView guesswork.
 */
import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { Dimensions, Keyboard, Platform, View, type KeyboardEvent } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { space } from '../ui/theme';

type Measurable = { measureInWindow?: (cb: (x: number, y: number, w: number, h: number) => void) => void };

/** Bottom padding of the composer: max(safe-area inset, 8) with the keyboard hidden; 8 while the keyboard covers the inset. */
export function composerBottomPadding(insetBottom: number, keyboardShown: boolean): number {
  return keyboardShown ? space.s : Math.max(insetBottom, space.s);
}

/** Pixels of the frame hidden by the keyboard: frame bottom minus keyboard top, never negative. */
export function keyboardOverlap(frameBottom: number, keyboardTop: number): number {
  return Math.max(0, Math.round(frameBottom - keyboardTop));
}

/** Screens with a bottom-pinned message composer: the floating "Update ready" banner is not shown over them. */
export const isChatRoute = (path: string | null | undefined) => /^\/(conversation\/|message\/|compose(\/|$|\?))/.test(path ?? '');

const KeyboardShown = createContext(false);
/** True while the keyboard is up inside a ChatFrame. */
export const useChatKeyboardShown = () => useContext(KeyboardShown);

export function ChatFrame({ children, testID }: { children: ReactNode; testID?: string }) {
  const ref = useRef<Measurable | null>(null);
  const [overlap, setOverlap] = useState(0);
  const [shown, setShown] = useState(false);
  useEffect(() => {
    const onShow = (e: KeyboardEvent) => {
      const top = e?.endCoordinates?.screenY;
      if (!Number.isFinite(top)) { setShown(true); return; }
      // iOS keyboardWillChangeFrame also fires while hiding (keyboard top at the bottom of the screen)
      setShown(top < Dimensions.get('screen').height - 1);
      ref.current?.measureInWindow?.((_x, y, _w, h) => { if (Number.isFinite(y) && Number.isFinite(h)) setOverlap(keyboardOverlap(y + h, top)); });
    };
    const onHide = () => { setShown(false); setOverlap(0); };
    const ios = Platform.OS === 'ios';
    const subs = [
      Keyboard.addListener(ios ? 'keyboardWillShow' : 'keyboardDidShow', onShow),
      Keyboard.addListener(ios ? 'keyboardWillHide' : 'keyboardDidHide', onHide),
      ...(ios ? [Keyboard.addListener('keyboardWillChangeFrame', onShow)] : []),
    ];
    return () => subs.forEach((s) => s.remove());
  }, []);
  return (
    <KeyboardShown.Provider value={shown}>
      <View ref={ref as never} collapsable={false} testID={testID ?? 'chat-frame'} style={{ flex: 1, paddingBottom: overlap }}>
        {children}
      </View>
    </KeyboardShown.Provider>
  );
}

/** Bottom padding for the composer inside a ChatFrame. */
export function useComposerBottomPadding(): number {
  const insets = useSafeAreaInsets();
  return composerBottomPadding(insets.bottom, useChatKeyboardShown());
}
