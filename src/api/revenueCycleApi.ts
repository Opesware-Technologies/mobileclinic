/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the revenue_cycle module (/api/v1/revenue-cycle: invoices, payments, payer conventions, letters of guarantee, cashier shifts).
 * NOT wired into any screen: components keep using the offline store until api.revenue_cycle is ON for the tenant (default OFF).
 * Amounts are computed and frozen by the server; the client never calculates prices or balances.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type Invoice = S['Invoice'];
export type InvoicePage = S['InvoicePage'];
export type InvoiceRequest = S['InvoiceRequest'];
export type Payment = S['Payment'];
export type PaymentPage = S['PaymentPage'];
export type PaymentRequest = S['PaymentRequest'];
export type PayerConvention = S['PayerConvention'];
export type PayerConventionPage = S['PayerConventionPage'];
export type PayerConventionRequest = S['PayerConventionRequest'];
export type LetterOfGuarantee = S['LetterOfGuarantee'];
export type LetterOfGuaranteePage = S['LetterOfGuaranteePage'];
export type LetterOfGuaranteeRequest = S['LetterOfGuaranteeRequest'];
export type PecConsumeRequest = S['PecConsumeRequest'];
export type CashierShift = S['CashierShift'];
export type CashierShiftPage = S['CashierShiftPage'];
export type CashierShiftRequest = S['CashierShiftRequest'];
export type CloseCashierShiftRequest = S['CloseCashierShiftRequest'];

export type PaymentGateway = S['PaymentGateway'];
export type PaymentGatewayPage = S['PaymentGatewayPage'];
export type PaymentGatewayRequest = S['PaymentGatewayRequest'];
export type PaymentGatewayUpdateRequest = S['PaymentGatewayUpdateRequest'];
export type PaymentGatewayPing = S['PaymentGatewayPing'];
export type GatewayLog = S['GatewayLog'];
export type GatewayLogPage = S['GatewayLogPage'];
export type GatewayLogRequest = S['GatewayLogRequest'];

export function createRevenueCycleApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/revenue-cycle');
  return {
    listInvoices: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<InvoicePage>('/invoices', o),
    createInvoice: (input: InvoiceRequest, key?: string) => m.create<Invoice>('/invoices', input, key),
    getInvoice: (id: string) => m.get<Invoice>(`/invoices/${enc(id)}`),
    listInvoicePayments: (invoiceId: string, o: ListOptions = {}) => m.get<PaymentPage>(`/invoices/${enc(invoiceId)}/payments`, o),
    /** Money movement: ALWAYS reuse the same key when retrying so a payment is never recorded twice. */
    recordPayment: (invoiceId: string, input: PaymentRequest, key?: string) => m.create<Payment>(`/invoices/${enc(invoiceId)}/payments`, input, key),
    listPayments: (o: ListOptions & { invoiceId?: string } = {}) => m.get<PaymentPage>('/payments', o),
    getPayment: (id: string) => m.get<Payment>(`/payments/${enc(id)}`),
    listPayerConventions: (o: ListOptions & { status?: string } = {}) => m.get<PayerConventionPage>('/payer-conventions', o),
    registerPayerConvention: (input: PayerConventionRequest, key?: string) => m.create<PayerConvention>('/payer-conventions', input, key),
    getPayerConvention: (id: string) => m.get<PayerConvention>(`/payer-conventions/${enc(id)}`),
    listLettersOfGuarantee: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<LetterOfGuaranteePage>('/letters-of-guarantee', o),
    issueLetterOfGuarantee: (input: LetterOfGuaranteeRequest, key?: string) => m.create<LetterOfGuarantee>('/letters-of-guarantee', input, key),
    getLetterOfGuarantee: (id: string) => m.get<LetterOfGuarantee>(`/letters-of-guarantee/${enc(id)}`),
    consumeLetterOfGuarantee: (id: string, input: PecConsumeRequest) => m.post<LetterOfGuarantee>(`/letters-of-guarantee/${enc(id)}/consumptions`, input),
    listPaymentGateways: (o: ListOptions = {}) => m.get<PaymentGatewayPage>('/payment-gateways', o),
    createPaymentGateway: (input: PaymentGatewayRequest, key?: string) => m.create<PaymentGateway>('/payment-gateways', input, key),
    getPaymentGateway: (id: string) => m.get<PaymentGateway>(`/payment-gateways/${enc(id)}`),
    updatePaymentGateway: (id: string, input: PaymentGatewayUpdateRequest, version?: number) => m.put<PaymentGateway>(`/payment-gateways/${enc(id)}`, input, version ?? input.version),
    pingPaymentGateway: (id: string) => m.post<PaymentGatewayPing>(`/payment-gateways/${enc(id)}/ping`, {}),
    listGatewayLogs: (o: ListOptions & { provider?: string } = {}) => m.get<GatewayLogPage>('/gateway-logs', o),
    recordGatewayLog: (input: GatewayLogRequest, key?: string) => m.create<GatewayLog>('/gateway-logs', input, key),
    listCashierShifts: (o: ListOptions & { status?: string } = {}) => m.get<CashierShiftPage>('/cashier-shifts', o),
    openCashierShift: (input: CashierShiftRequest, key?: string) => m.create<CashierShift>('/cashier-shifts', input, key),
    getCashierShift: (id: string) => m.get<CashierShift>(`/cashier-shifts/${enc(id)}`),
    closeCashierShift: (id: string, input: CloseCashierShiftRequest) => m.post<CashierShift>(`/cashier-shifts/${enc(id)}/close`, input),
  };
}
