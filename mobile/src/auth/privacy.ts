/**
 * S-04 screen privacy (pure rules; wiring in app/_layout.tsx and AppProvider).
 *  - Screenshots / screen recording (Android FLAG_SECURE, iOS capture blanking via expo-screen-capture) are PREVENTED by default and allowed
 *    only on an explicit allow-list of routes that never show patient data. New screens are protected without any change here.
 *  - The app-switcher snapshot is covered by an opaque privacy overlay as soon as the app leaves 'active' (iOS snapshots on 'inactive',
 *    before 'background' and before the lock screen can render).
 */
import type { AppStateStatus } from 'react-native';

/** Top-level routes without patient data. Anything not listed (staff, patient portal, sync, verify, index...) is protected. */
export const CAPTURE_ALLOWED_ROUTES: readonly string[] = ['login', 'lock', 'about', 'settings'];

export function captureAllowed(segments: readonly string[]): boolean {
  const top = segments[0];
  return top !== undefined && CAPTURE_ALLOWED_ROUTES.includes(top);
}

/** Cover the UI unless the app is in the foreground. */
export function privacyCover(state: AppStateStatus): boolean {
  return state !== 'active';
}

export interface ScreenCaptureLike {
  preventScreenCaptureAsync(tag?: string): Promise<void>;
  allowScreenCaptureAsync(tag?: string): Promise<void>;
}

/** Applies the rule for the current route; returns what it did. Errors (web, unsupported) are swallowed: the overlay still applies. */
export async function applyCapturePolicy(sc: ScreenCaptureLike, segments: readonly string[]): Promise<'allowed' | 'prevented'> {
  const allow = captureAllowed(segments);
  await (allow ? sc.allowScreenCaptureAsync('medicabria') : sc.preventScreenCaptureAsync('medicabria')).catch(() => undefined);
  return allow ? 'allowed' : 'prevented';
}
