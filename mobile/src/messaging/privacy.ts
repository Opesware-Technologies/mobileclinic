/**
 * Health Chat privacy on top of S-04 (src/auth/privacy.ts):
 *  - S-04 already blocks capture (Android FLAG_SECURE, iOS capture blanking) on every route that is not allow-listed and covers the app-switcher
 *    snapshot. Health Chat screens additionally hold their own capture lock (tag "health-chat"), so they stay protected even if the route
 *    allow-list changes or a chat is embedded in another screen (iPad split view).
 *  - iOS cannot block a screenshot, only detect it: on a protected route the app reports screenshot_detected (best effort; 404 ignored) and
 *    shows a warning. Android blocks the capture itself (FLAG_SECURE), so no listener is registered there.
 * JS only (expo-screen-capture is already in the binary).
 */
import { captureAllowed } from '../auth/privacy';
import { screenName } from '../lib/telemetry';

export const CHAT_CAPTURE_TAG = 'health-chat';

export interface CaptureLock { preventScreenCaptureAsync(tag?: string): Promise<void>; allowScreenCaptureAsync(tag?: string): Promise<void> }

/** Takes the Health Chat capture lock; the returned function releases it (errors swallowed: web / unsupported). */
export function holdChatCaptureLock(sc: CaptureLock): () => void {
  sc.preventScreenCaptureAsync(CHAT_CAPTURE_TAG).catch(() => undefined);
  return () => { sc.allowScreenCaptureAsync(CHAT_CAPTURE_TAG).catch(() => undefined); };
}

/** Whether a screenshot on this route is reported + warned about (iOS, protected route). */
export const detectScreenshots = (platform: string, segments: readonly string[]) => platform === 'ios' && segments.length > 0 && !captureAllowed(segments);

/** The telemetry payload of a detected screenshot: sanitised screen name, and the conversation id when on a Health Chat. */
export function screenshotReport(segments: readonly string[], params: Record<string, string | string[] | undefined>) {
  const onChat = segments.includes('conversation') || segments.includes('message');
  const raw = params.id;
  const id = Array.isArray(raw) ? raw[0] : raw;
  return { eventType: 'screenshot_detected' as const, screen: screenName(segments), conversationId: onChat && id && id !== 'new' ? id : null };
}
