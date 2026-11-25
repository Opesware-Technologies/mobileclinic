import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { RELEASE_NOTES } from '../notes';
import { bulletsOf, notesFor } from '../notesView';

// eslint-disable-next-line @typescript-eslint/no-require-imports
const { parseChangelog, bumpPatch, prependRelease, flatNotes } = require('../../../scripts/changelog.cjs') as typeof import('../../../scripts/changelog.cjs');

const SAMPLE = `# Changelog

Intro text.

## [Unreleased]
- not released yet

## [1.2.0] - 2026-12-01
### English
#### Added
- Passkeys
- Long item that
  wraps onto a second line
#### Fixed
- Crash on start
### Français
#### Ajouté
- Clés d'accès
#### Corrigé
- Plantage au démarrage

## [1.1.0] - 2026-11-01
### English
- Loose bullet without a group
### Français
- Puce sans groupe
`;

describe('changelog parser', () => {
  const r = parseChangelog(SAMPLE);
  it('skips Unreleased and keeps release order (newest first)', () => expect(r.map((x) => x.version)).toEqual(['1.2.0', '1.1.0']));
  it('reads dates, groups and both languages', () => {
    expect(r[0]!.date).toBe('2026-12-01');
    expect(r[0]!.en).toEqual([{ title: 'Added', items: ['Passkeys', 'Long item that wraps onto a second line'] }, { title: 'Fixed', items: ['Crash on start'] }]);
    expect(r[0]!.fr.map((g) => g.title)).toEqual(['Ajouté', 'Corrigé']);
  });
  it('bullets without a group go to an untitled group', () => expect(r[1]!.en).toEqual([{ title: '', items: ['Loose bullet without a group'] }]));
  it('flatNotes falls back to English when a language is missing', () => {
    expect(flatNotes(r[0], 'fr')).toEqual(["Clés d'accès", 'Plantage au démarrage']);
    expect(flatNotes({ version: '9.9.9', date: null, en: [{ title: '', items: ['x'] }], fr: [] }, 'fr')).toEqual(['x']);
  });
});

describe('release script helpers', () => {
  it('bumps the patch only', () => {
    expect(bumpPatch('1.0.0')).toBe('1.0.1');
    expect(bumpPatch('2.9.19')).toBe('2.9.20');
    expect(() => bumpPatch('v1')).toThrow();
  });
  it('prepends a bilingual entry below Unreleased', () => {
    const md = prependRelease(SAMPLE, { version: '1.2.1', date: '2026-12-02', en: ['Faster search'], fr: ['Recherche plus rapide'] });
    const r = parseChangelog(md);
    expect(r.map((x) => x.version)).toEqual(['1.2.1', '1.2.0', '1.1.0']);
    expect(r[0]).toEqual({ version: '1.2.1', date: '2026-12-02', en: [{ title: 'Changed', items: ['Faster search'] }], fr: [{ title: 'Modifié', items: ['Recherche plus rapide'] }] });
    expect(md.indexOf('## [Unreleased]')).toBeLessThan(md.indexOf('## [1.2.1]'));
    expect(md).toContain('- not released yet');
  });
  it('works on a changelog without Unreleased or releases', () => {
    const r = parseChangelog(prependRelease('# Changelog\n', { version: '0.0.1', date: '2026-01-01', en: ['a'], fr: ['b'] }));
    expect(r).toHaveLength(1);
  });
});

describe('generated release notes', () => {
  const md = readFileSync(join(__dirname, '../../../CHANGELOG.md'), 'utf8');
  it('src/release/notes.ts matches CHANGELOG.md (run npm run release:notes)', () => expect(RELEASE_NOTES).toEqual(parseChangelog(md)));
  it('every release has English and French notes', () => {
    for (const n of RELEASE_NOTES) { expect(bulletsOf(n, 'en').length).toBeGreaterThan(0); expect(n.fr.flatMap((g) => g.items).length).toBeGreaterThan(0); }
  });
  it('the app version has notes', () => {
    const cfg = readFileSync(join(__dirname, '../../../app.config.ts'), 'utf8');
    const v = /APP_VERSION = '([^']+)'/.exec(cfg)![1]!;
    expect(notesFor(v)?.version).toBe(v);
    expect(notesFor('0.0.0')).toBeNull();
  });
});
