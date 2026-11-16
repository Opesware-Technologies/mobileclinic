/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for revenue-cycle pricing settings/readiness/import/export, journal entries and invoice-line pricing.
 * Used only when the tenant flag api.revenue_cycle is ON. The client never computes or invents a price or an amount.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type PricingReadiness = S['PricingReadiness'];
export type PricingSettings = S['PricingSettings'];
export type PricingSettingsRequest = S['PricingSettingsRequest'];
export type PriceImportResult = S['PriceImportResult'];
export type JournalEntry = S['JournalEntry'];
export type JournalEntryPage = S['JournalEntryPage'];
export type JournalEntryRequest = S['JournalEntryRequest'];
export type PricedInvoiceLine = S['PricedInvoiceLine'];
export type JournalType = JournalEntry['transactionType'];
export const JOURNAL_TYPES: readonly JournalType[] = ['patient_billing', 'momo_collection', 'tariff_adjustment', 'cnps_subsidy'];

export function createPricingMoneyApi(client: Client) {
  const rev = moduleCalls(client, '/api/v1/revenue-cycle');
  return {
    getSettings: () => rev.get<PricingSettings>('/pricing/settings'),
    setSettings: (input: PricingSettingsRequest) => rev.put<PricingSettings>('/pricing/settings', input),
    getReadiness: () => rev.get<PricingReadiness>('/pricing/readiness'),
    exportCsv: () => rev.get<string>('/pricing/export'),
    importCsv: (csv: string, dryRun: boolean) => rev.post<PriceImportResult>('/pricing/import', { csv, dryRun }),
    listJournal: (o: ListOptions & { transactionType?: JournalType } = {}) => rev.get<JournalEntryPage>('/journal-entries', o),
    recordJournal: (input: JournalEntryRequest, key?: string) => rev.create<JournalEntry>('/journal-entries', input, key),
    /** Prices ONE unpriced line at the unit price typed by the cashier (whole XAF). The contract carries no reason field. */
    priceLine: (invoiceId: string, position: number, unitPrice: number) =>
      rev.post<PricedInvoiceLine>(`/invoices/${enc(invoiceId)}/lines/${enc(String(position))}/price`, { unitPrice }),
  };
}
export type PricingMoneyApi = ReturnType<typeof createPricingMoneyApi>;
