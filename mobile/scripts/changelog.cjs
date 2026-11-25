/**
 * Parser/writer for mobile/CHANGELOG.md (Keep a Changelog 1.1, bilingual). Plain CommonJS so the release script, app.config.ts and
 * jest all share it. Each release:
 *
 *   ## [1.0.1] - 2026-11-21
 *   ### English
 *   #### Fixed
 *   - Item
 *   ### Français
 *   #### Corrigé
 *   - Élément
 *
 * `## [Unreleased]` is kept at the top and skipped. Bullets outside a `####` group land in a group with an empty title.
 */
'use strict';

const RELEASE_RE = /^## \[(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)\](?:\s+-\s+(\d{4}-\d{2}-\d{2}))?\s*$/;
const LANG_RE = /^### (English|Français|Francais|EN|FR)\s*$/i;

function langOf(h) { return /^(english|en)$/i.test(h) ? 'en' : 'fr'; }

/** @returns {{version: string, date: string|null, en: {title: string, items: string[]}[], fr: {title: string, items: string[]}[]}[]} */
function parseChangelog(md) {
  const out = [];
  let rel = null;
  let lang = null;
  let group = null;
  for (const raw of String(md).split(/\r?\n/)) {
    const line = raw.trimEnd();
    if (line.startsWith('## ')) {
      const m = RELEASE_RE.exec(line);
      rel = m ? { version: m[1], date: m[2] ?? null, en: [], fr: [] } : null;
      if (rel) out.push(rel);
      lang = null; group = null;
      continue;
    }
    if (!rel) continue;
    const lm = LANG_RE.exec(line);
    if (lm) { lang = langOf(lm[1]); group = null; continue; }
    if (!lang) continue;
    if (line.startsWith('#### ')) { group = { title: line.slice(5).trim(), items: [] }; rel[lang].push(group); continue; }
    const bm = /^\s*[-*]\s+(.+)$/.exec(line);
    if (bm) {
      if (!group) { group = { title: '', items: [] }; rel[lang].push(group); }
      group.items.push(bm[1].trim());
    } else if (group && group.items.length && /^\s{2,}\S/.test(raw)) {
      group.items[group.items.length - 1] += ` ${line.trim()}`; // wrapped bullet
    }
  }
  return out;
}

function bumpPatch(v) {
  const m = /^(\d+)\.(\d+)\.(\d+)/.exec(v);
  if (!m) throw new Error(`not a semantic version: ${v}`);
  return `${m[1]}.${m[2]}.${Number(m[3]) + 1}`;
}

/** Inserts a release section below `## [Unreleased]` (or below the preamble when there is none). */
function prependRelease(md, { version, date, en, fr, enGroup = 'Changed', frGroup = 'Modifié' }) {
  const bullets = (arr) => arr.map((s) => `- ${s}`).join('\n');
  const section = `## [${version}] - ${date}\n### English\n#### ${enGroup}\n${bullets(en)}\n### Français\n#### ${frGroup}\n${bullets(fr)}\n`;
  const lines = String(md).split('\n');
  let at = lines.findIndex((l) => RELEASE_RE.test(l.trimEnd()));
  if (at < 0) at = lines.length;
  const unrel = lines.findIndex((l) => /^## \[Unreleased\]/i.test(l));
  if (unrel >= 0 && unrel < at) {
    // keep anything listed under Unreleased where it is; the new release goes right after that block
    at = lines.findIndex((l, i) => i > unrel && l.startsWith('## '));
    if (at < 0) at = lines.length;
  }
  const before = lines.slice(0, at).join('\n').replace(/\n*$/, '\n\n');
  return `${before}${section}\n${lines.slice(at).join('\n')}`.replace(/\n{3,}/g, '\n\n');
}

/** Flat bullet list of one release in one language (what the update banner and What's new show). */
function flatNotes(release, lang) {
  if (!release) return [];
  return (release[lang] && release[lang].length ? release[lang] : release.en).flatMap((g) => g.items);
}

module.exports = { parseChangelog, bumpPatch, prependRelease, flatNotes };
