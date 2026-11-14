import { describeClient, type Row } from './apiHarness';
import { createRevenueCycleApi } from '../api/revenueCycleApi';

type A = ReturnType<typeof createRevenueCycleApi>;
const B = '/api/v1/revenue-cycle';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listInvoices', call: (a) => a.listInvoices({ patientId: 'p', status: 'open' }), method: 'GET', path: `${B}/invoices?patientId=p&status=open`, idem: false },
  { name: 'createInvoice', call: (a) => a.createInvoice(body), method: 'POST', path: `${B}/invoices`, idem: true, body: { x: 1 } },
  { name: 'getInvoice', call: (a) => a.getInvoice('i1'), method: 'GET', path: `${B}/invoices/i1`, idem: false },
  { name: 'listInvoicePayments', call: (a) => a.listInvoicePayments('i1'), method: 'GET', path: `${B}/invoices/i1/payments`, idem: false },
  { name: 'recordPayment', call: (a) => a.recordPayment('i1', body), method: 'POST', path: `${B}/invoices/i1/payments`, idem: true, body: { x: 1 } },
  { name: 'listPayments', call: (a) => a.listPayments({ invoiceId: 'i1' }), method: 'GET', path: `${B}/payments?invoiceId=i1`, idem: false },
  { name: 'getPayment', call: (a) => a.getPayment('p1'), method: 'GET', path: `${B}/payments/p1`, idem: false },
  { name: 'listPayerConventions', call: (a) => a.listPayerConventions({ status: 'active' }), method: 'GET', path: `${B}/payer-conventions?status=active`, idem: false },
  { name: 'registerPayerConvention', call: (a) => a.registerPayerConvention(body), method: 'POST', path: `${B}/payer-conventions`, idem: true, body: { x: 1 } },
  { name: 'getPayerConvention', call: (a) => a.getPayerConvention('c1'), method: 'GET', path: `${B}/payer-conventions/c1`, idem: false },
  { name: 'listLettersOfGuarantee', call: (a) => a.listLettersOfGuarantee({ patientId: 'p' }), method: 'GET', path: `${B}/letters-of-guarantee?patientId=p`, idem: false },
  { name: 'issueLetterOfGuarantee', call: (a) => a.issueLetterOfGuarantee(body), method: 'POST', path: `${B}/letters-of-guarantee`, idem: true, body: { x: 1 } },
  { name: 'getLetterOfGuarantee', call: (a) => a.getLetterOfGuarantee('g1'), method: 'GET', path: `${B}/letters-of-guarantee/g1`, idem: false },
  { name: 'consumeLetterOfGuarantee', call: (a) => a.consumeLetterOfGuarantee('g1', body), method: 'POST', path: `${B}/letters-of-guarantee/g1/consumptions`, idem: false, body: { x: 1 } },
  { name: 'listCashierShifts', call: (a) => a.listCashierShifts({ status: 'open' }), method: 'GET', path: `${B}/cashier-shifts?status=open`, idem: false },
  { name: 'openCashierShift', call: (a) => a.openCashierShift(body), method: 'POST', path: `${B}/cashier-shifts`, idem: true, body: { x: 1 } },
  { name: 'getCashierShift', call: (a) => a.getCashierShift('s1'), method: 'GET', path: `${B}/cashier-shifts/s1`, idem: false },
  { name: 'closeCashierShift', call: (a) => a.closeCashierShift('s1', body), method: 'POST', path: `${B}/cashier-shifts/s1/close`, idem: false, body: { x: 1 } },
];
describeClient('revenue cycle', (c) => createRevenueCycleApi(c), rows, { idemRetry: (a, k) => a.recordPayment('i1', body, k) });
