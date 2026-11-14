/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Parses docs/LAUNCH_BLOCKERS.md tables (Key | Pri | Owner role | Why it blocks | Minimal decision needed | Sources) into data.
 * Used by scripts/generate-launch-blockers.ts (writes launchBlockers.generated.ts) and by the freshness test (D260).
 * Nothing is interpreted beyond the text: flags are only those literally named as `api.<module>` in the priority cell.
 */
export interface LaunchBlocker {
  key: string;
  section: string;
  priority: string;
  /** 'LC' | 'LC-if' | 'W' derived from the first token of the priority cell. */
  level: 'LC' | 'LC-if' | 'W';
  /** api.<module> flags named in the priority cell (e.g. "LC-if `api.diagnostics`"). */
  flags: string[];
  owner: string;
  why: string;
  decision: string;
}

const strip = (s: string) => s.replace(/`/g, '').trim();

export function parseLaunchBlockers(md: string): LaunchBlocker[] {
  const out: LaunchBlocker[] = [];
  let section = '';
  for (const line of md.split('\n')) {
    const h = /^## (.+)$/.exec(line);
    if (h) { section = h[1].trim(); continue; }
    if (!/^\| [A-Z]\d+ \|/.test(line)) continue;
    const cells = line.split('|').slice(1, -1).map((c) => c.trim());
    if (cells.length < 5) continue;
    const [key, priority, owner, why, decision] = cells;
    const level = priority.startsWith('LC-if') ? 'LC-if' : priority.startsWith('LC') ? 'LC' : 'W';
    const flags = Array.from(priority.matchAll(/`api\.([a-z_]+)`/g)).map((m) => m[1]);
    out.push({ key, section, priority: strip(priority), level, flags, owner: strip(owner), why: strip(why), decision: strip(decision) });
  }
  return out;
}

/** Stable, dependency-free hash of the source markdown (FNV-1a 32-bit); used only to detect a stale generated file. */
export function sourceHash(md: string): string {
  let h = 0x811c9dc5;
  for (let i = 0; i < md.length; i++) { h ^= md.charCodeAt(i); h = Math.imul(h, 0x01000193); }
  return (h >>> 0).toString(16).padStart(8, '0');
}
