/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the billing screens (invoices, payments, cashier shifts, payer conventions, letters of guarantee).
 *  - mode 'offline' (flag api.revenue_cycle OFF or runtime missing): screens use offlineDb exactly as before.
 *  - mode 'api': typed revenue_cycle client. Money is whole XAF (decimals are rejected before any request); amounts, balances,
 *    overpayment and numbering are server-owned. Reads may show the offline copy with a visible banner; writes never fall back.
 */
import { useCallback, useState } from 'react';
import type { BillingInvoice, PaymentTransaction, CashierShiftRecord, PayerConvention as UiConvention, LetterOfGuarantee as UiLog } from '../types/index';
import { collectAll } from './apiCommon';
import {
  createRevenueCycleApi, type Invoice, type Payment, type CashierShift, type PayerConvention, type LetterOfGuarantee,
  type InvoiceRequest, type PaymentRequest, type LetterOfGuaranteeRequest,
} from './revenueCycleApi';
import { useModuleApi, useIdempotencyKeys, useApiLoad, isWholeXaf } from './dataSourceCommon';

export type RevenueApi = ReturnType<typeof createRevenueCycleApi>;

export function toUiInvoice(i: Invoice): BillingInvoice {
  return {
    id: i.id, patientId: i.patientId, patientName: i.patientName ?? '', issuedAt: i.issuedAt ?? '', dueDate: i.dueDate ?? '',
    status: i.status,
    lines: (i.lines ?? []).map((l, n) => ({ id: `${i.id}-${n + 1}`, description: l.description, category: l.category, quantity: l.quantity, unitPrice: l.unitPrice, total: l.total })),
    subtotal: i.subtotal, tax: i.tax, discount: i.discount, totalAmount: i.totalAmount, balanceDue: i.balanceDue,
    insurancePolicyId: i.insurancePolicyId ?? undefined,
  };
}
export function toUiPayment(p: Payment): PaymentTransaction {
  return { id: p.id, invoiceId: p.invoiceId, amount: p.amount, method: p.method, provider: p.provider ?? undefined, reference: p.reference ?? '', timestamp: p.paidAt, recordedBy: '' };
}
export function toUiShift(s: CashierShift): CashierShiftRecord {
  return {
    id: s.id, shiftCode: s.shiftCode, cashierId: '', cashierName: s.cashierName ?? '', deskName: s.deskName ?? '', openedAt: s.openedAt ?? '',
    closedAt: s.closedAt ?? undefined, status: s.status, openingFloatXaf: s.openingFloatXaf, cashCollectedXaf: s.cashCollectedXaf,
    mtnMomoCollectedXaf: s.mtnMomoCollectedXaf ?? 0, orangeMoneyCollectedXaf: s.orangeMoneyCollectedXaf ?? 0,
    insurancePecVouchersXaf: s.insurancePecVouchersXaf ?? 0, refundsDisbursedXaf: s.refundsDisbursedXaf ?? 0,
    expectedClosingCashXaf: s.expectedClosingCashXaf, countedPhysicalCashXaf: s.countedPhysicalCashXaf ?? undefined,
    varianceXaf: s.varianceXaf ?? undefined, supervisorSignOff: s.supervisorSignOff ?? undefined, notes: s.notes ?? undefined,
  };
}
export function toUiConvention(c: PayerConvention): UiConvention {
  return {
    id: c.id, conventionCode: c.conventionCode, payerName: c.payerName, payerType: c.payerType,
    negotiatedDiscountPct: c.negotiatedDiscountPct ?? 0, defaultCoPayPct: c.defaultCoPayPct ?? 0,
    annualCeilingPerBeneficiaryXaf: c.annualCeilingPerBeneficiaryXaf ?? 0, claimSubmissionChannel: c.claimSubmissionChannel ?? 'PORTAL',
    paymentTermsDays: c.paymentTermsDays ?? 0, validFrom: c.validFrom ?? '', validUntil: c.validUntil ?? '', status: c.status,
    contactPerson: c.contactPerson ?? '', contactPhone: c.contactPhone ?? '',
  };
}
export function toUiLog(l: LetterOfGuarantee): UiLog {
  return {
    id: l.id, pecNumber: l.pecNumber, patientId: l.patientId, patientName: l.patientName ?? '', payerName: l.payerName ?? '', conventionId: l.conventionId,
    coveragePct: l.coveragePct, ceilingAmountXaf: l.ceilingAmountXaf, consumedAmountXaf: l.consumedAmountXaf,
    coveredServices: (l.coveredServices ?? []) as UiLog['coveredServices'], issuedAt: l.issuedAt ?? '', expiresAt: l.expiresAt ?? '',
    authorizedBy: '', diagnosisCode: l.diagnosisCode ?? undefined, status: l.status, notes: l.notes ?? undefined,
  };
}

export interface BillingSnapshot { invoices: BillingInvoice[]; payments: PaymentTransaction[]; shifts: CashierShiftRecord[] }
export interface PayerSnapshot { conventions: UiConvention[]; letters: UiLog[] }

export async function loadBilling(api: RevenueApi): Promise<BillingSnapshot> {
  const [i, p, s] = await Promise.all([
    collectAll((cursor) => api.listInvoices({ cursor, limit: 200 })),
    collectAll((cursor) => api.listPayments({ cursor, limit: 200 })),
    collectAll((cursor) => api.listCashierShifts({ cursor, limit: 200 })),
  ]);
  return { invoices: i.map(toUiInvoice), payments: p.map(toUiPayment), shifts: s.map(toUiShift) };
}
export async function loadPayer(api: RevenueApi): Promise<PayerSnapshot> {
  const [c, l] = await Promise.all([
    collectAll((cursor) => api.listPayerConventions({ cursor, limit: 200 })),
    collectAll((cursor) => api.listLettersOfGuarantee({ cursor, limit: 200 })),
  ]);
  return { conventions: c.map(toUiConvention), letters: l.map(toUiLog) };
}

function requireXaf(label: string, n: unknown, min = 0) {
  if (!isWholeXaf(n, min)) throw new Error(`${label} must be a whole number of XAF${min > 0 ? ` (at least ${min})` : ''}; decimals are not accepted.`);
}

/** `scope` picks what is loaded: 'billing' (invoices/payments/shifts) or 'payer' (conventions/letters of guarantee). */
export function useRevenueSource(scope: 'billing' | 'payer') {
  const api = useModuleApi('revenue_cycle', createRevenueCycleApi);
  const keys = useIdempotencyKeys();
  const [tick, setTick] = useState(0);
  const reload = useCallback(() => setTick((n) => n + 1), []);
  const billing = useApiLoad<BillingSnapshot>(api, api && scope === 'billing' ? () => loadBilling(api) : null, tick);
  const payer = useApiLoad<PayerSnapshot>(api, api && scope === 'payer' ? () => loadPayer(api) : null, tick);
  const need = () => { if (!api) throw new Error('The revenue API is not enabled for this tenant.'); return api; };

  const createInvoice = useCallback(async (input: InvoiceRequest) => {
    const a = need();
    for (const l of input.lines) { requireXaf('Unit price', l.unitPrice); if (!Number.isInteger(l.quantity) || l.quantity < 1) throw new Error('Quantity must be a whole number of at least 1.'); }
    requireXaf('Discount', input.discount ?? 0); requireXaf('Tax', input.tax ?? 0);
    const out = await a.createInvoice(input, keys.keyFor({ k: 'inv', input })); keys.done({ k: 'inv', input }); reload(); return toUiInvoice(out);
  }, [api, keys, reload]);

  /** Overpayment (amount > balance due) is rejected by the server and surfaces as its problem message. */
  const recordPayment = useCallback(async (invoiceId: string, input: PaymentRequest) => {
    const a = need();
    requireXaf('Payment amount', input.amount, 1);
    if (input.method !== 'cash' && !(input.reference ?? '').trim()) throw new Error('A payment reference is required for non-cash payments.');
    const fp = { k: 'pay', invoiceId, input };
    const out = await a.recordPayment(invoiceId, input, keys.keyFor(fp)); keys.done(fp); reload(); return toUiPayment(out);
  }, [api, keys, reload]);

  const openShift = useCallback(async (deskName: string, openingFloatXaf: number, cashierName?: string | null, notes?: string | null) => {
    const a = need();
    requireXaf('Opening float', openingFloatXaf);
    const input = { deskName, openingFloatXaf, cashierName: cashierName ?? null, notes: notes ?? null };
    const out = await a.openCashierShift(input, keys.keyFor({ k: 'shift', input })); keys.done({ k: 'shift', input }); reload(); return toUiShift(out);
  }, [api, keys, reload]);

  const closeShift = useCallback(async (id: string, countedPhysicalCashXaf: number, supervisorSignOff: string, notes?: string | null) => {
    const a = need();
    requireXaf('Counted cash', countedPhysicalCashXaf);
    const out = await a.closeCashierShift(id, { countedPhysicalCashXaf, supervisorSignOff, notes: notes ?? null }); reload(); return toUiShift(out);
  }, [api, reload]);

  const issueLetter = useCallback(async (input: LetterOfGuaranteeRequest) => {
    const a = need();
    requireXaf('Ceiling', input.ceilingAmountXaf);
    const out = await a.issueLetterOfGuarantee(input, keys.keyFor({ k: 'pec', input })); keys.done({ k: 'pec', input }); reload(); return toUiLog(out);
  }, [api, keys, reload]);

  return {
    mode: (api ? 'api' : 'offline') as 'api' | 'offline', api,
    billing: billing.data, payer: payer.data, loadError: scope === 'billing' ? billing.loadError : payer.loadError,
    reload, createInvoice, recordPayment, openShift, closeShift, issueLetter,
  };
}
