/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the clinical rules ported to Java (triage score BR-001, CDS alerts BR-002, NEWS2 BR-003).
 * The vectors are produced by running the REAL TypeScript code over boundary sweeps plus seeded random combinations, and are consumed by
 * the Java parity tests (src/test/java/.../ClinicalRulesParityTest). Once the file exists this test FAILS if the TypeScript behaviour
 * changes, so TypeScript and Java cannot drift silently. Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run clinicalRulesGolden
 * Presentation fields (CSS classes) and time-based alert ids are excluded: they are not clinical rules.
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { offlineDb } from '../offlineSqlEngine.ts';
import { calculateNews2Score } from '../wave2Engine.ts';
import type { VitalSigns } from '../../types/index.ts';

const FILE = path.resolve('src/test/resources/golden/clinical-rules-vectors.json');

function lcg(seed: number) {
  let s = seed >>> 0;
  return () => {
    s = (Math.imul(s, 1664525) + 1013904223) >>> 0;
    return s / 4294967296;
  };
}

const POOLS: Record<keyof Omit<VitalSigns, 'weightKg' | 'diastolicBp'>, Array<number | undefined>> = {
  systolicBp: [undefined, 0, 60, 79, 80, 85, 89, 90, 100, 101, 120, 144, 145, 169, 170, 179, 180, 199, 200, 230],
  heartRate: [undefined, 0, 40, 44, 45, 54, 55, 90, 91, 99, 100, 110, 114, 115, 120, 134, 135, 140, 141, 160],
  spO2Percent: [undefined, 0, 85, 89, 90, 93, 94, 95, 96, 99],
  temperatureC: [undefined, 0, 34, 34.9, 35, 35.5, 36, 36.6, 37.7, 37.8, 38.3, 38.4, 38.5, 39.4, 39.5, 41],
  bloodGlucoseMgDl: [undefined, 0, 40, 49, 50, 100, 219, 220, 300, 301, 349, 350, 500],
  respiratoryRate: [undefined, 0, 8, 9, 16, 20, 21, 22, 23, 24, 31, 32, 40],
};
const NORMAL: Record<keyof typeof POOLS, number> = { systolicBp: 120, heartRate: 72, spO2Percent: 98, temperatureC: 36.6, bloodGlucoseMgDl: 100, respiratoryRate: 16 };
const PAIN = [0, 1, 4, 5, 7, 8, 10];
const AGES = [0, 1, 4, 5, 10, 14, 15, 30, 64, 65, 90];
const KEYS = Object.keys(POOLS) as Array<keyof typeof POOLS>;

function vitals(pick: (k: keyof typeof POOLS) => number | undefined): VitalSigns {
  const v: Record<string, number> = {};
  for (const k of KEYS) {
    const x = pick(k);
    if (x !== undefined) v[k] = x;
  }
  return v as VitalSigns;
}

function triageOut(v: VitalSigns | undefined, pain: number) {
  const r = offlineDb.calculateAutomatedTriageScore(v, pain, 30);
  return { score: r.score, acuity: r.acuity, label: r.label, triggers: r.triggers, rationale: r.rationale, recommendedAction: r.recommendedAction };
}

function build() {
  const rnd = lcg(20261113);
  const choose = <T,>(a: T[]) => a[Math.floor(rnd() * a.length)];
  const triage: unknown[] = [];
  const cds: unknown[] = [];
  const news2: unknown[] = [];

  // no vitals at all
  for (const p of [0, 1, 4, 5, 7, 8, 9, 10]) triage.push({ vitals: null, painScore: p, out: triageOut(undefined, p) });
  // one-at-a-time boundary sweeps
  for (const k of KEYS) for (const val of POOLS[k]) for (const p of [0, 5, 8]) {
    const v = vitals((kk) => (kk === k ? val : undefined));
    triage.push({ vitals: v, painScore: p, out: triageOut(v, p) });
  }
  // seeded random combinations
  for (let i = 0; i < 2400; i++) {
    const q = [0.12, 0.25, 0.5, 1][i % 4];          // probability that a field is drawn from the abnormal pool instead of the normal value
    const v = vitals((k) => (rnd() < q ? choose(POOLS[k]) : NORMAL[k]));
    const p = rnd() < q ? choose(PAIN) : 1;
    triage.push({ vitals: v, painScore: p, out: triageOut(v, p) });
  }
  for (let i = 0; i < 1500; i++) {
    const q = [0.12, 0.25, 0.5, 1][i % 4];
    const v = vitals((k) => (rnd() < q ? choose(POOLS[k]) : NORMAL[k]));
    const age = choose(AGES);
    const out = offlineDb.evaluateCdsRules(v, age).map((a) => ({ type: a.type, severity: a.severity, title: a.title, message: a.message, recommendation: a.recommendation, triggeredBy: a.triggeredBy }));
    cds.push({ vitals: v, age, out });
  }
  for (const k of KEYS) for (const val of POOLS[k]) for (const age of AGES) {
    const v = vitals((kk) => (kk === k ? val : undefined));
    const out = offlineDb.evaluateCdsRules(v, age).map((a) => ({ type: a.type, severity: a.severity, title: a.title, message: a.message, recommendation: a.recommendation, triggeredBy: a.triggeredBy }));
    cds.push({ vitals: v, age, out });
  }
  const RR = [3, 8, 9, 11, 12, 20, 21, 24, 25, 30];
  const SPO2 = [85, 91, 92, 93, 94, 95, 96, 99];
  const SBP = [70, 90, 91, 100, 101, 110, 111, 150, 219, 220, 230];
  const HR = [35, 40, 41, 50, 51, 90, 91, 110, 111, 130, 131, 150];
  const TEMP = [34, 35, 35.1, 36, 36.1, 37, 38, 38.1, 39, 39.1, 40];
  const AVPU = ['A', 'V', 'P', 'U'] as const;
  for (let i = 0; i < 2500; i++) {
    const q = [0.08, 0.15, 0.3, 0.6, 1][i % 5];      // mostly-normal inputs so low and medium risk are well covered
    const b = <T,>(pool: T[], normal: T) => (rnd() < q ? choose(pool) : normal);
    const input = { respiratoryRate: b(RR, 16), spo2Pct: b(SPO2, 98), onSupplementalO2: rnd() < q / 2, systolicBp: b(SBP, 120), heartRate: b(HR, 70), temperatureCelsius: b(TEMP, 37), avpuLevel: b([...AVPU], 'A' as const) };
    news2.push({ in: input, out: calculateNews2Score(input) });
  }
  return JSON.parse(JSON.stringify({ generator: 'src/db/__tests__/clinicalRulesGolden.test.ts', triage, cds, news2 }));
}

describe('golden vectors for the Java parity tests', () => {
  it('match the committed file (TypeScript clinical rules did not change)', () => {
    const fresh = build();
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(fresh));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.triage.length).toBeGreaterThan(2500);
    expect(committed.cds.length).toBeGreaterThan(1500);
    expect(committed.news2.length).toBe(2500);
    expect(committed).toEqual(fresh);
  });

  it('exercises every acuity level and every alert type (vectors are meaningful)', () => {
    const c = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(new Set(c.triage.map((t: any) => t.out.acuity))).toEqual(new Set(['emergency', 'urgent', 'routine']));
    expect(new Set(c.cds.flatMap((t: any) => t.out.map((a: any) => a.type)))).toEqual(new Set(['sepsis', 'dehydration', 'hypoxia', 'hyperglycemia', 'hypertension']));
    expect(new Set(c.cds.flatMap((t: any) => t.out.map((a: any) => a.severity)))).toEqual(new Set(['warning', 'critical']));
    expect(new Set(c.news2.map((t: any) => t.out.riskLevel))).toEqual(new Set(['low', 'medium', 'high']));
  });
});
