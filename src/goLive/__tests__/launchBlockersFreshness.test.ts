/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D260: the generated launch-blocker data must match docs/LAUNCH_BLOCKERS.md. If this fails, run
 *   npx tsx scripts/generate-launch-blockers.ts
 */
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { parseLaunchBlockers, sourceHash } from '../launchBlockersParser';
import { LAUNCH_BLOCKERS, LAUNCH_BLOCKERS_SOURCE_HASH } from '../launchBlockers.generated';

const md = readFileSync('docs/LAUNCH_BLOCKERS.md', 'utf8');

describe('launch blockers generated data', () => {
  it('is fresh (hash and content match the markdown)', () => {
    expect(LAUNCH_BLOCKERS_SOURCE_HASH).toBe(sourceHash(md));
    expect(LAUNCH_BLOCKERS).toEqual(parseLaunchBlockers(md));
  });

  it('parses every table row, with unique keys and only literal api.<module> flags', () => {
    const rows = md.split('\n').filter((l) => /^\| [A-Z]\d+ \|/.test(l)).length;
    expect(LAUNCH_BLOCKERS).toHaveLength(rows);
    expect(new Set(LAUNCH_BLOCKERS.map((b) => b.key)).size).toBe(rows);
    const c4 = LAUNCH_BLOCKERS.find((b) => b.key === 'C4')!;
    expect(c4.level).toBe('LC-if');
    expect(c4.flags).toEqual(['diagnostics']);
    expect(LAUNCH_BLOCKERS.find((b) => b.key === 'I1')!.level).toBe('LC');
  });
});
