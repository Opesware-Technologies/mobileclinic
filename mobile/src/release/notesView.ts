/** Release notes lookup over the generated changelog module. */
import { RELEASE_NOTES, type ReleaseNote } from './notes';

export function notesFor(version: string | null | undefined, notes: readonly ReleaseNote[] = RELEASE_NOTES): ReleaseNote | null {
  if (!version) return notes[0] ?? null;
  return notes.find((n) => n.version === version) ?? null;
}

export function bulletsOf(note: ReleaseNote | null, lang: 'en' | 'fr'): string[] {
  if (!note) return [];
  const groups = note[lang].length ? note[lang] : note.en;
  return groups.flatMap((g) => g.items);
}
