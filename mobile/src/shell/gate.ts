/**
 * Root-layout gating for the app shell, kept pure so it is unit-tested. Runs BEFORE the existing session routing in app/_layout.tsx and returns a
 * route to replace to, or null to let the session routing decide.
 */
import type { AppState } from './version';

export type EndReason = 'expired' | 'inactive' | null;
export type Consent = 'unknown' | 'needed' | 'ok';

export interface GateInput {
  status: 'loading' | 'signedOut' | 'locked' | 'signedIn';
  /** First route segment (undefined at the root). */
  top: string | undefined;
  appState: AppState;
  endReason: EndReason;
  consent: Consent;
  /** null while still reading the flag from storage. */
  onboarded: boolean | null;
  supportedExperience: boolean;
}

/** Routes reachable while blocked by maintenance / a required update, or signed out. */
export const SHELL_PUBLIC = ['about', 'help', 'maintenance', 'update', 'session-expired', 'whats-new'];

export function shellRoute(i: GateInput): string | null {
  const top = i.top ?? '';
  if (i.appState === 'maintenance') return top === 'maintenance' || top === 'help' ? null : '/maintenance';
  if (top === 'maintenance') return '/';
  if (i.appState === 'updateRequired') return top === 'update' || top === 'help' ? null : '/update';
  if (top === 'update' && i.status !== 'signedIn') return null;
  if (i.status === 'signedOut') {
    if (i.endReason && top !== 'session-expired' && top !== 'login' && !SHELL_PUBLIC.includes(top)) return '/session-expired';
    return null;
  }
  if (i.status !== 'signedIn' || !i.supportedExperience) return null;
  if (i.consent === 'needed') return top === 'consent' ? null : '/consent';
  if (top === 'consent' && i.consent === 'ok') return null;   // the rights screens live under /consent too
  if (i.consent === 'ok' && i.onboarded === false) return top === 'onboarding' ? null : '/onboarding';
  return null;
}
