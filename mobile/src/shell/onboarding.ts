/** First-run onboarding: three short screens per audience. The "seen" flag is not PHI and is kept per audience in plain storage. */
import type { ShellKey } from './strings';

export type Audience = 'staff' | 'patient';
export interface Slide { icon: 'shield-checkmark-outline' | 'cloud-offline-outline' | 'people-outline' | 'calendar-outline' | 'document-text-outline' | 'lock-closed-outline'; title: ShellKey; body: ShellKey }

export const SLIDES: Record<Audience, Slide[]> = {
  staff: [
    { icon: 'people-outline', title: 'ob_staff1_t', body: 'ob_staff1_b' },
    { icon: 'cloud-offline-outline', title: 'ob_staff2_t', body: 'ob_staff2_b' },
    { icon: 'lock-closed-outline', title: 'ob_staff3_t', body: 'ob_staff3_b' },
  ],
  patient: [
    { icon: 'calendar-outline', title: 'ob_pat1_t', body: 'ob_pat1_b' },
    { icon: 'document-text-outline', title: 'ob_pat2_t', body: 'ob_pat2_b' },
    { icon: 'shield-checkmark-outline', title: 'ob_pat3_t', body: 'ob_pat3_b' },
  ],
};

export interface KV { getItem(k: string): Promise<string | null>; setItem(k: string, v: string): Promise<void>; removeItem?(k: string): Promise<void> }
/** Bump to show onboarding again after a major redesign. */
export const ONBOARDING_VERSION = '1';
export const onboardingKey = (a: Audience) => `mb.onboarded.${a}`;

export async function hasOnboarded(store: KV, a: Audience): Promise<boolean> {
  try { return (await store.getItem(onboardingKey(a))) === ONBOARDING_VERSION; } catch { return true; }   // storage failure must not trap the user
}
export async function markOnboarded(store: KV, a: Audience): Promise<void> {
  try { await store.setItem(onboardingKey(a), ONBOARDING_VERSION); } catch { /* best effort */ }
}
