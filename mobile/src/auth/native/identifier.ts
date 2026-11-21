/**
 * Sign-in identifier: one field that accepts a phone number, a staff ID or an email. The type is detected as the user types (a small chip
 * shows it) and the value is normalised before it is sent to POST /auth/native/start. The server normalises again; this only makes the
 * common Cameroonian forms (6XXXXXXXX, 237…, 00237…) and the picked country code explicit.
 */
export type IdentifierKind = 'email' | 'phone' | 'staffId' | 'empty';

export interface Country { iso: string; dial: string; name: { en: string; fr: string }; /** national significant number length(s), for the hint only */ nsn?: number[] }

/** Default first; then CEMAC and neighbours, then frequent diaspora countries. */
export const COUNTRIES: readonly Country[] = [
  { iso: 'CM', dial: '237', name: { en: 'Cameroon', fr: 'Cameroun' }, nsn: [9] },
  { iso: 'NG', dial: '234', name: { en: 'Nigeria', fr: 'Nigeria' }, nsn: [10] },
  { iso: 'GA', dial: '241', name: { en: 'Gabon', fr: 'Gabon' }, nsn: [8, 9] },
  { iso: 'TD', dial: '235', name: { en: 'Chad', fr: 'Tchad' }, nsn: [8] },
  { iso: 'CF', dial: '236', name: { en: 'Central African Republic', fr: 'République centrafricaine' }, nsn: [8] },
  { iso: 'CG', dial: '242', name: { en: 'Congo', fr: 'Congo' }, nsn: [9] },
  { iso: 'CD', dial: '243', name: { en: 'DR Congo', fr: 'RD Congo' }, nsn: [9] },
  { iso: 'GQ', dial: '240', name: { en: 'Equatorial Guinea', fr: 'Guinée équatoriale' }, nsn: [9] },
  { iso: 'CI', dial: '225', name: { en: "Côte d'Ivoire", fr: "Côte d'Ivoire" }, nsn: [10] },
  { iso: 'SN', dial: '221', name: { en: 'Senegal', fr: 'Sénégal' }, nsn: [9] },
  { iso: 'GH', dial: '233', name: { en: 'Ghana', fr: 'Ghana' }, nsn: [9] },
  { iso: 'FR', dial: '33', name: { en: 'France', fr: 'France' }, nsn: [9] },
  { iso: 'BE', dial: '32', name: { en: 'Belgium', fr: 'Belgique' }, nsn: [8, 9] },
  { iso: 'CH', dial: '41', name: { en: 'Switzerland', fr: 'Suisse' }, nsn: [9] },
  { iso: 'DE', dial: '49', name: { en: 'Germany', fr: 'Allemagne' } },
  { iso: 'GB', dial: '44', name: { en: 'United Kingdom', fr: 'Royaume-Uni' }, nsn: [10] },
  { iso: 'US', dial: '1', name: { en: 'United States / Canada', fr: 'États-Unis / Canada' }, nsn: [10] },
];
export const DEFAULT_COUNTRY: Country = COUNTRIES[0]!;

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
/** Characters people type inside phone numbers. */
const PHONE_PUNCT = /[\s().\-/]/g;

/** What the field currently looks like. A partial email (has "@") is already "email" so the chip does not flicker. */
export function detectIdentifier(raw: string): IdentifierKind {
  const v = raw.trim();
  if (!v) return 'empty';
  if (v.includes('@')) return 'email';
  const compact = v.replace(PHONE_PUNCT, '');
  if (/^(\+|00)\d*$/.test(compact)) return 'phone';
  // 8+ digits = phone; shorter all-digit values and anything with letters are staff IDs (e.g. "MB-0042", "10442")
  if (/^\d+$/.test(compact) && compact.length >= 8) return 'phone';
  return 'staffId';
}

/** True when the user typed the country code themselves (+…, 00…, or a number that starts with the picked dial code at full length). */
export function hasExplicitCountry(raw: string, country: Country = DEFAULT_COUNTRY): boolean {
  const c = raw.trim().replace(PHONE_PUNCT, '');
  if (c.startsWith('+') || c.startsWith('00')) return true;
  return c.startsWith(country.dial) && !!country.nsn && country.nsn.some((n) => c.length === country.dial.length + n);
}

/** E.164 for phones; the picked country applies only when the number has no country code of its own. */
export function normalisePhone(raw: string, country: Country = DEFAULT_COUNTRY): string {
  let c = raw.trim().replace(PHONE_PUNCT, '');
  if (c.startsWith('+')) return `+${c.slice(1).replace(/\D/g, '')}`;
  if (c.startsWith('00')) return `+${c.slice(2)}`;
  if (hasExplicitCountry(c, country)) return `+${c}`;
  // national trunk prefix "0" (FR/BE/CH/GB/…); Cameroon numbers have none
  if (c.startsWith('0') && country.iso !== 'CM') c = c.slice(1);
  return `+${country.dial}${c}`;
}

export interface NormalisedIdentifier { kind: IdentifierKind; value: string }

export function normaliseIdentifier(raw: string, country: Country = DEFAULT_COUNTRY): NormalisedIdentifier {
  const kind = detectIdentifier(raw);
  const v = raw.trim();
  if (kind === 'email') return { kind, value: v.toLowerCase() };
  if (kind === 'phone') return { kind, value: normalisePhone(v, country) };
  if (kind === 'staffId') return { kind, value: v }; // as typed (IDs may be case-sensitive); the server normalises
  return { kind, value: '' };
}

/** Enough to submit? (Format only; never says whether an account exists.) */
export function identifierLooksValid(raw: string, country: Country = DEFAULT_COUNTRY): boolean {
  const { kind, value } = normaliseIdentifier(raw, country);
  if (kind === 'email') return EMAIL_RE.test(value);
  if (kind === 'phone') return /^\+\d{8,15}$/.test(value);
  if (kind === 'staffId') return value.length >= 3 && value.length <= 64;
  return false;
}

export function countryByDial(e164: string): Country | null {
  const d = e164.replace(/^\+/, '');
  return [...COUNTRIES].sort((a, b) => b.dial.length - a.dial.length).find((c) => d.startsWith(c.dial)) ?? null;
}
