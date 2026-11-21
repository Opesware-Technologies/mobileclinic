export interface ChangelogGroup { title: string; items: string[] }
export interface ChangelogRelease { version: string; date: string | null; en: ChangelogGroup[]; fr: ChangelogGroup[] }
export function parseChangelog(md: string): ChangelogRelease[];
export function bumpPatch(v: string): string;
export function prependRelease(md: string, r: { version: string; date: string; en: string[]; fr: string[]; enGroup?: string; frGroup?: string }): string;
export function flatNotes(release: ChangelogRelease | undefined, lang: 'en' | 'fr'): string[];
