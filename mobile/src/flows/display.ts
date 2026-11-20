import { formatDate } from '../ui/format';

/** D-21: people are shown by name plus a second identifier (clinic number), never by a raw id. */
export function patientLabel(name: string | null | undefined, clinicNumber: string | null | undefined): string {
  const n = (name ?? '').trim();
  const c = (clinicNumber ?? '').trim();
  if (n && c) return `${n} · ${c}`;
  return n || c || '—';
}

export function formatDateTime(iso: string | null | undefined, lang: 'en' | 'fr'): string {
  // W9 D-08: one formatter for the whole app (app language, no seconds)
  if (!iso) return '—';
  return formatDate(iso, lang, 'dateTime');
}
