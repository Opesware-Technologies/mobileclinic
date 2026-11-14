/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * PARITY FIXTURE: the TypeScript engine's own seed export (offlineDb.exportJson(), i.e. the shape the Legacy Data Import screen consumes), reduced to the
 * collections that have a Java importer. The seed is synthetic demo data that already lives in the repository (no real data). The Java test
 * ImportParityTest feeds this file through every importer, so a change of the TypeScript shape fails here and then there.
 * Regenerate deliberately with: UPDATE_GOLDEN=1 npx vitest run tsSeedExport
 */
import { describe, it, expect } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import { offlineDb } from '../offlineSqlEngine.ts';

const FILE = path.resolve('src/test/resources/parity/ts-seed-export.json');
const KEYS = ['patients', 'policies', 'verificationLogs', 'preconsults', 'vitals', 'encounters', 'followups', 'inventory', 'labOrders', 'radiologyStudies',
  'wards', 'beds', 'admissions', 'nursingNotes', 'pregnancyRecords', 'hivRecords', 'alerts', 'messages', 'smsLogs', 'remoteConsults', 'resources', 'bookings',
  'shifts', 'invoices', 'payments', 'tariffPrices', 'accountingJournal', 'payerConventions', 'lettersOfGuarantee', 'cashierShifts', 'staffEmployees',
  'payrollSlips', 'auditLogs', 'globalAuditLogs', 'changeRequests', 'terminologyConcepts', 'versionedForms', 'formSubmissions', 'workflowRules',
  'notificationTemplates', 'licensingAgreements', 'deidentificationPipelines', 'scrubbingLogs'];

function build() {
  offlineDb.resetToDefault();
  const all = JSON.parse(offlineDb.exportJson());
  // Collections the engine materialises lazily (seed defaults) are read through the same getters the screens use.
  const e = offlineDb as any;
  const viaGetter: Record<string, () => unknown> = {
    policies: () => e.getInsurancePolicies(), verificationLogs: () => e.getInsuranceVerificationLogs(), resources: () => e.getResources(),
    bookings: () => e.getBookings(), shifts: () => e.getStaffShifts(), tariffPrices: () => e.getTariffPricing(), accountingJournal: () => e.getAccountingJournal(),
    payerConventions: () => e.getPayerConventions(), lettersOfGuarantee: () => e.getLettersOfGuarantee(), cashierShifts: () => e.getCashierShifts(),
    staffEmployees: () => e.getStaffEmployees(), payrollSlips: () => e.getPayrollSlips(), globalAuditLogs: () => e.getGlobalAuditLogs(),
    changeRequests: () => e.getChangeRequests(), terminologyConcepts: () => e.getTerminologyConcepts(), versionedForms: () => e.getVersionedForms(),
    formSubmissions: () => e.getFormSubmissions(), workflowRules: () => e.getWorkflowRules(), notificationTemplates: () => e.getNotificationTemplates(),
    licensingAgreements: () => e.getFacilityLicensingAgreements(), deidentificationPipelines: () => e.getDeidentificationPipelines(), scrubbingLogs: () => e.getScrubbingLogs(),
    auditLogs: () => e.getSystemAuditLogs(),
  };
  const out: Record<string, unknown> = {};
  for (const k of KEYS) out[k] = JSON.parse(JSON.stringify(viaGetter[k] ? viaGetter[k]() : all[k] ?? []));
  return out;
}

describe('TS seed export fixture for the Java import parity test', () => {
  it('matches the committed fixture shape (collections and record counts)', () => {
    const built = build();
    if (process.env.UPDATE_GOLDEN || !fs.existsSync(FILE)) {
      fs.mkdirSync(path.dirname(FILE), { recursive: true });
      fs.writeFileSync(FILE, JSON.stringify(built, null, 1) + '\n');
    }
    const committed = JSON.parse(fs.readFileSync(FILE, 'utf8'));
    for (const k of KEYS) {
      expect(Array.isArray(committed[k]), k).toBe(true);
      expect((committed[k] as unknown[]).length, k).toBe((built[k] as unknown[]).length);
      const a = (built[k] as Record<string, unknown>[])[0], b = (committed[k] as Record<string, unknown>[])[0];
      if (a && b) expect(Object.keys(b).sort(), k).toEqual(Object.keys(a).sort());
    }
  });
});
