/**
 * Regenerates src/goLive/launchBlockers.generated.ts from docs/LAUNCH_BLOCKERS.md.
 * Run: npx tsx scripts/generate-launch-blockers.ts   (the freshness test fails until this is re-run after editing the doc)
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { parseLaunchBlockers, sourceHash } from '../src/goLive/launchBlockersParser';

const md = readFileSync('docs/LAUNCH_BLOCKERS.md', 'utf8');
const rows = parseLaunchBlockers(md);
const body = `/* AUTO-GENERATED from docs/LAUNCH_BLOCKERS.md by scripts/generate-launch-blockers.ts. Do not edit by hand. */
import type { LaunchBlocker } from './launchBlockersParser';

export const LAUNCH_BLOCKERS_SOURCE_HASH = '${sourceHash(md)}';
export const LAUNCH_BLOCKERS: LaunchBlocker[] = ${JSON.stringify(rows, null, 2)};
`;
writeFileSync('src/goLive/launchBlockers.generated.ts', body);
console.log(`wrote ${rows.length} blockers`);
