#!/usr/bin/env node
/**
 * JS-only release over the air:
 *   npm run release:update -- --notes "Faster patient search" [--notes-fr "Recherche de patients plus rapide"] [--channel production] [--dry-run]
 *
 * 1. bumps the PATCH version in app.config.ts (and package.json),
 * 2. prepends a bilingual entry to CHANGELOG.md and regenerates src/release/notes.ts,
 * 3. runs `eas update --branch <channel> --message "<version>: <notes>" --private-key-path <key>` (skipped with --dry-run).
 *    Code signing is OFF on the Expo Starter plan: without a key the update is published UNSIGNED (with a loud warning).
 *    Once signing is re-enabled (Production plan), pass --private-key-path <file> or set OTA_PRIVATE_KEY_PATH (owner-held, never in git).
 *
 * Only for JavaScript/asset changes. A native change (new native module, config plugin, permission, SDK upgrade) changes the
 * fingerprint runtime version: the update would reach no installed build, so ship a store build instead (see README "Releases").
 * Multiple notes: separate them with " | ".
 */
import { execFileSync } from 'node:child_process';
import { readFileSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { renderNotesModule } from './release-notes.mjs';

const require = createRequire(import.meta.url);
const { bumpPatch, prependRelease } = require('./changelog.cjs');
const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const CHANNELS = ['development', 'preview', 'production'];

function arg(name) {
  const i = process.argv.indexOf(`--${name}`);
  return i >= 0 ? process.argv[i + 1] : undefined;
}
const split = (s) => (s ?? '').split('|').map((x) => x.trim()).filter(Boolean);

const en = split(arg('notes'));
let fr = split(arg('notes-fr'));
const channel = arg('channel') ?? 'production';
const dry = process.argv.includes('--dry-run');
const keyPath = arg('private-key-path') ?? process.env.OTA_PRIVATE_KEY_PATH;
if (!en.length) { console.error('Usage: npm run release:update -- --notes "What changed" [--notes-fr "Ce qui a changé"] [--channel production] [--dry-run]'); process.exit(2); }
if (!CHANNELS.includes(channel)) { console.error(`--channel must be one of ${CHANNELS.join(', ')}`); process.exit(2); }
if (!keyPath) console.warn('!!! WARNING: publishing an UNSIGNED OTA update (no --private-key-path / OTA_PRIVATE_KEY_PATH). Code signing is OFF on the Expo Starter plan; re-enable it before a Play Store launch (README "OTA code signing"). !!!');
if (!fr.length) { console.warn('warning: no --notes-fr given; the French notes repeat the English text. Pass --notes-fr next time.'); fr = en; }

const cfgPath = join(root, 'app.config.ts');
const cfg = readFileSync(cfgPath, 'utf8');
const m = /APP_VERSION = '(\d+\.\d+\.\d+)'/.exec(cfg);
if (!m) { console.error('APP_VERSION not found in app.config.ts'); process.exit(1); }
const next = bumpPatch(m[1]);
const date = new Date().toISOString().slice(0, 10);

writeFileSync(cfgPath, cfg.replace(m[0], `APP_VERSION = '${next}'`));
const pkgPath = join(root, 'package.json');
const pkg = JSON.parse(readFileSync(pkgPath, 'utf8'));
pkg.version = next;
writeFileSync(pkgPath, `${JSON.stringify(pkg, null, 2)}\n`);
const clPath = join(root, 'CHANGELOG.md');
const md = prependRelease(readFileSync(clPath, 'utf8'), { version: next, date, en, fr });
writeFileSync(clPath, md);
writeFileSync(join(root, 'src/release/notes.ts'), renderNotesModule(md));
console.log(`version ${m[1]} -> ${next}; CHANGELOG.md and src/release/notes.ts updated`);

const message = `${next}: ${en.join('; ')}`;
const cmd = ['eas-cli@16.28.0', 'update', '--branch', channel, '--message', message, '--non-interactive', ...(keyPath ? ['--private-key-path', keyPath] : [])];
if (dry) { console.log(`dry run: would run npx ${cmd.join(' ')}`); process.exit(0); }
execFileSync('npx', cmd, { cwd: root, stdio: 'inherit', env: { ...process.env, RELEASE_CHANNEL: channel } });
console.log(`published ${next} to branch ${channel}. Commit app.config.ts, package.json, CHANGELOG.md and src/release/notes.ts.`);
