/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the finance reports (/api/v1/revenue-cycle/reports/*, flag api.revenue_cycle) and the payroll summary
 * (/api/v1/workforce/payroll-summary, flag api.workforce). Read-only. Amounts are whole XAF as the server computed them; never recalculated here.
 */
import type { components } from './generated/opes-v1';
import { type Client, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ArAgeingReport = S['ArAgeingReport'];
export type DailyCashReport = S['DailyCashReport'];
export type ShiftReconciliationPage = S['ShiftReconciliationPage'];
export type ClaimsDenialReport = S['ClaimsDenialReport'];
export type AdjustmentPage = S['AdjustmentPage'];
export type TaxSummaryReport = S['TaxSummaryReport'];
export type TrialBalanceReport = S['TrialBalanceReport'];
export type ProfitLossReport = S['ProfitLossReport'];
export type BalanceSheetReport = S['BalanceSheetReport'];
export type PayrollSummary = S['PayrollSummary'];

export interface RangeQuery { from?: string; to?: string; tz?: string; cursor?: string; limit?: number; status?: string; kind?: string }

export function createFinanceReportsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/revenue-cycle/reports');
  const q = (o: object) => o as Record<string, string | number | undefined>;
  return {
    arAgeing: (o: { asOf?: string; tz?: string } = {}) => m.get<ArAgeingReport>('/ar-ageing', q(o)),
    dailyCash: (o: RangeQuery = {}) => m.get<DailyCashReport>('/daily-cash', q(o)),
    cashierShifts: (o: RangeQuery = {}) => m.get<ShiftReconciliationPage>('/cashier-shifts', q(o)),
    claimsDenials: (o: RangeQuery = {}) => m.get<ClaimsDenialReport>('/claims-denials', q(o)),
    adjustments: (o: RangeQuery = {}) => m.get<AdjustmentPage>('/adjustments', q(o)),
    taxSummary: (o: RangeQuery = {}) => m.get<TaxSummaryReport>('/tax-summary', q(o)),
    trialBalance: (o: { asOf?: string } = {}) => m.get<TrialBalanceReport>('/trial-balance', q(o)),
    profitLoss: (o: { from?: string; to?: string } = {}) => m.get<ProfitLossReport>('/profit-loss', q(o)),
    balanceSheet: (o: { asOf?: string } = {}) => m.get<BalanceSheetReport>('/balance-sheet', q(o)),
  };
}
export type FinanceReportsApi = ReturnType<typeof createFinanceReportsApi>;

export function createPayrollSummaryApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/workforce');
  return { summary: (o: { fromMonth?: string; toMonth?: string } = {}) => m.get<PayrollSummary>('/payroll-summary', o as Record<string, string | undefined>) };
}
