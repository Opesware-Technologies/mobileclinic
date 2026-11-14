/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * GOLDEN VECTORS for the licensing compensation arithmetic ported to Java (D46). Produced by running the REAL TypeScript methods (claimInKindCompensation,
 * claimCashCompensationPayout, incrementAgreementRecords) on the seeded Hôpital Général de Yaoundé agreement, in sequence, recording balance and counters after
 * each step. The Java parity test replays the same sequence. Only inputs where the Java deliberately keeps the TypeScript behaviour are included: quantities
 * 1..6 (TypeScript also accepted 0 and negative quantities and ignored stock: documented defects fixed in Java).
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run licensingGolden
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { offlineDb } from '../offlineSqlEngine.ts';
import { IN_KIND_CATALOG } from '../pharmacyDataEngine.ts';

const FILE = path.resolve('src/test/resources/golden/licensing-vectors.json');
const FACILITY = 'th-hgy-001';

function lcg(seed: number) {
  let s = seed >>> 0;
  return () => { s = (Math.imul(s, 1664525) + 1013904223) >>> 0; return s / 0x100000000; };
}

function snapshot() {
  const a = offlineDb.getFacilityLicensingAgreement(FACILITY);
  return { balance: a.accruedCompensationBalanceXaf, records: a.totalRecordsContributed, cash: a.totalCashDisbursedXaf, inKind: a.totalInKindClaimedValueXaf };
}

function build() {
  const rnd = lcg(20261114);
  const start = snapshot();
  const steps: Array<Record<string, unknown>> = [];
  const inStock = IN_KIND_CATALOG.filter((p) => p.inStock);
  for (let i = 0; i < 400; i++) {
    const r0 = rnd();
    const kind = r0 < 0.4 ? 0 : r0 < 0.55 ? 1 : 2;
    if (kind === 0) {
      const p = inStock[Math.floor(rnd() * inStock.length)];
      const quantity = 1 + Math.floor(rnd() * 6);
      const r = offlineDb.claimInKindCompensation(FACILITY, p.id, quantity);
      steps.push({ op: 'claim', productId: p.id, quantity, success: r.success, delivery: r.delivery ? { totalEquivalentValueXaf: r.delivery.totalEquivalentValueXaf, recordsDeducted: r.delivery.recordsDeducted } : null, after: snapshot() });
    } else if (kind === 1) {
      const amount = [1, 500, 1000, 5000, 20000, 50000, 90000, 100000, 1000000][Math.floor(rnd() * 9)];
      const r = offlineDb.claimCashCompensationPayout(FACILITY, amount, 'mobile_money', 'acct');
      steps.push({ op: 'payout', amountXaf: amount, success: r.success, after: snapshot() });
    } else {
      const count = 1 + Math.floor(rnd() * 2500);
      (offlineDb as unknown as { incrementAgreementRecords(f: string, c: number): void }).incrementAgreementRecords(FACILITY, count);
      steps.push({ op: 'accrue', count, success: true, after: snapshot() });
    }
  }
  return { start, steps };
}

describe('golden vectors: licensing compensation arithmetic', () => {
  it('matches the committed vectors (regenerate with UPDATE_GOLDEN=1)', () => {
    const doc = { rule: 'licensing compensation', cashPerHundredRecordsXaf: 500, ...build() };
    if (process.env.UPDATE_GOLDEN === '1' || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(doc));
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    expect(committed.steps.length).toBe(400);
    expect(committed.steps.some((s: { op: string; success: boolean }) => s.op === 'claim' && s.success)).toBe(true);
    expect(committed.steps.some((s: { op: string; success: boolean }) => s.op === 'claim' && !s.success)).toBe(true);
    expect(JSON.parse(JSON.stringify(doc))).toEqual(committed);
  });
});
