/** Help & support: configurable clinic contact and a "report a problem" mail with app/device diagnostics (never PHI, never tokens). */
const env = (k: string, d: string) => (process.env[k] ?? '').trim() || d;
export const SUPPORT_EMAIL = env('EXPO_PUBLIC_SUPPORT_EMAIL', 'support@medicabria.com');
/** Optional clinic phone (E.164). Empty => the call button is hidden; set per deployment. */
export const SUPPORT_PHONE = env('EXPO_PUBLIC_SUPPORT_PHONE', '');

export interface Diagnostics { appVersion: string; build: string; platform: string; osVersion: string; device: string; locale: string }

/** Strips anything that looks like a token, e-mail or long digit run (phone, MRN) from the free text before it leaves the device. */
export function scrub(text: string): string {
  return text
    .replace(/eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]*/g, '[token]')
    .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '[email]')
    .replace(/\+?\d[\d\s-]{6,}\d/g, '[number]')
    .slice(0, 2000);
}

export function problemReport(description: string, d: Diagnostics, subject: string): { subject: string; body: string; mailto: string } {
  const body = [scrub(description.trim()), '', '---',
    `App: ${d.appVersion} (${d.build})`, `Platform: ${d.platform} ${d.osVersion}`, `Device: ${d.device}`, `Locale: ${d.locale}`].join('\n');
  return { subject, body, mailto: `mailto:${SUPPORT_EMAIL}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}` };
}
