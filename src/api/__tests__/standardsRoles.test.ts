/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The per-module standards role sets in standardsApi.ts must match the server's role lists (src/test/resources/authz/expected-roles.json,
 * the same file the authorization-matrix e2e asserts), for every generated standards module.
 */
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import {
  STANDARDS_MODULES, STANDARDS_ROLES, canReadStandardsModule, canReviewStandardsModule, canWriteStandardsModule,
  canReadStandards, canWriteStandards,
} from '../standardsApi';

const expected = JSON.parse(readFileSync(resolve(__dirname, '../../test/resources/authz/expected-roles.json'), 'utf8')) as Record<string, string[]>;
import { ALL_ROLES } from '../../navigation/roles';

/** Login roles the web app has no role for (ward_nurse, pharmacy_assistant, auditor: mobile / server only) are left out of the comparison. */
const WEB_ROLES = new Set<string>(ALL_ROLES);
const sorted = (xs: readonly string[] | undefined) => [...(xs ?? [])].filter((r) => WEB_ROLES.has(r)).sort();

describe('standards role sets match the server (expected-roles.json)', () => {
  it('covers every generated standards module', () => {
    expect(STANDARDS_MODULES.length).toBeGreaterThan(0);
    for (const m of STANDARDS_MODULES) expect(STANDARDS_ROLES[m.module], m.module).toBeDefined();
  });

  it.each(STANDARDS_MODULES.map((m) => [m.module, m.basePath]))('%s', (module, base) => {
    const set = STANDARDS_ROLES[module];
    expect(sorted(set.read), `${module} read (assessments)`).toEqual(sorted(expected[`GET ${base}/assessments`]));
    expect(sorted(set.read), `${module} read (standards)`).toEqual(sorted(expected[`GET ${base}/standards`]));
    expect(sorted(set.write), `${module} write`).toEqual(sorted(expected[`POST ${base}/assessments`]));
    expect(sorted(set.review), `${module} review`).toEqual(sorted(expected[`POST ${base}/assessments/{id}/review`]));
    expect(sorted(set.config), `${module} rule-config`).toEqual(sorted(expected[`PUT ${base}/rule-config/{ruleCode}`]));
  });

  it('nurse: reads and records the four nursing packs, reviews contact-centre only', () => {
    const nurseRead = STANDARDS_MODULES.filter((m) => canReadStandardsModule(m.module, 'triage_nurse')).map((m) => m.module).sort();
    expect(nurseRead).toEqual(['chw_mobile', 'contact_centre', 'dermatology_wound_care', 'home_health_palliative']);
    for (const m of nurseRead) expect(canWriteStandardsModule(m, ['triage_nurse'])).toBe(true);
    expect(STANDARDS_MODULES.filter((m) => canReviewStandardsModule(m.module, 'triage_nurse')).map((m) => m.module)).toEqual(['contact_centre']);
    // Backward-compatible module-blind helpers: true when the role may use ANY pack.
    expect(canReadStandards('triage_nurse')).toBe(true);
    expect(canWriteStandards('triage_nurse')).toBe(true);
    expect(canReadStandards('cashier')).toBe(false);
  });
});
