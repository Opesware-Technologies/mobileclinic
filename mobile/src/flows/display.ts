/** D-21: people are shown by name plus a second identifier (clinic number), never by a raw id. */
export function patientLabel(name: string | null | undefined, clinicNumber: string | null | undefined): string {
  const n = (name ?? '').trim();
  const c = (clinicNumber ?? '').trim();
  if (n && c) return `${n} · ${c}`;
  return n || c || '—';
}

export function formatDateTime(iso: string | null | undefined, lang: 'en' | 'fr'): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleString(lang === 'fr' ? 'fr-FR' : 'en-GB', { dateStyle: 'medium', timeStyle: 'short' });
}
