/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the platform metrics (module 85) ported to Java (ControlPlane.Metrics). Produced by running the REAL TypeScript method
 * offlineDb.getPlatformMetrics() over seeded pseudo-random tenant lists (statuses, beds, fees) and consumed by the Java parity test; the test fails if the
 * TypeScript behaviour changes. Only the stored fields are compared (counts by status, total beds, total monthly fees).
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run platformMetricsGolden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { offlineDb } from '../offlineSqlEngine.ts';

const FILE = path.resolve('src/test/resources/golden/platform-metrics-vectors.json');
const STATUSES = ['active', 'suspended', 'pending', 'trial', 'past_due'] as const;

function lcg(seed: number) {
  let s = seed >>> 0;
  return () => { s = (Math.imul(s, 1664525) + 1013904223) >>> 0; return s / 0x100000000; };
}

function build() {
  const rnd = lcg(20261114);
  const vectors: Array<{ in: Array<{ status: string; bedCapacity: number; monthlyFeeXaf: number }>; out: Record<string, number> }> = [];
  const state = (offlineDb as unknown as { state: { tenantHospitals: unknown[] } }).state;
  const original = state.tenantHospitals;
  try {
    for (let n = 0; n < 300; n++) {
      const size = 1 + Math.floor(rnd() * 25);   // never empty: TypeScript re-seeds its demo tenants when the list is empty
      const rows = Array.from({ length: size }, () => ({
        status: STATUSES[Math.floor(rnd() * STATUSES.length)],
        bedCapacity: Math.floor(rnd() * 600),
        monthlyFeeXaf: [0, 250000, 450000, 950000, Math.floor(rnd() * 2000000)][Math.floor(rnd() * 5)],
      }));
      state.tenantHospitals = rows.map((r, i) => ({ id: `t${i}`, name: `T${i}`, subscriptionStatus: r.status, bedCapacity: r.bedCapacity, monthlyFeeXaf: r.monthlyFeeXaf,
        activeStaff: 1, monthlyPatients: 1, syncHealth: 'healthy' }));
      const m = offlineDb.getPlatformMetrics();
      vectors.push({ in: rows, out: { totalHospitals: m.totalHospitals, activeHospitals: m.activeHospitals, trialHospitals: m.trialHospitals,
        pastDueHospitals: m.pastDueHospitals, totalBeds: m.totalBeds, totalMrrXaf: m.totalMrrXaf } });
    }
  } finally {
    state.tenantHospitals = original;
  }
  return vectors;
}

describe('golden vectors: platform metrics (module 85)', () => {
  it('matches the committed vectors (regenerate with UPDATE_GOLDEN=1)', () => {
    const vectors = build();
    const doc = { rule: 'getPlatformMetrics', count: vectors.length, vectors };
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(doc));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.count).toBe(300);
    expect(JSON.parse(JSON.stringify(doc))).toEqual(committed);
  });
});
