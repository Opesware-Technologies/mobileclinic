#!/usr/bin/env node
/** Regenerates src/release/notes.ts from CHANGELOG.md. Run by `npm run release:notes` and by `npm run release:update`. `--check` fails when stale. */
import { readFileSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const { parseChangelog } = require('./changelog.cjs');
const root = join(dirname(fileURLToPath(import.meta.url)), '..');

export function renderNotesModule(md) {
  const releases = parseChangelog(md);
  return `/**
 * GENERATED from mobile/CHANGELOG.md by scripts/release-notes.mjs. Do not edit by hand: edit the changelog and run \`npm run release:notes\`.
 */
export interface ReleaseNoteGroup { title: string; items: string[] }
export interface ReleaseNote { version: string; date: string | null; en: ReleaseNoteGroup[]; fr: ReleaseNoteGroup[] }

export const RELEASE_NOTES: readonly ReleaseNote[] = ${JSON.stringify(releases, null, 2)};
`;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const out = renderNotesModule(readFileSync(join(root, 'CHANGELOG.md'), 'utf8'));
  const target = join(root, 'src/release/notes.ts');
  if (process.argv.includes('--check')) {
    if (readFileSync(target, 'utf8') !== out) { console.error('src/release/notes.ts is stale: run npm run release:notes'); process.exit(1); }
  } else {
    writeFileSync(target, out);
    console.log('wrote src/release/notes.ts');
  }
}
