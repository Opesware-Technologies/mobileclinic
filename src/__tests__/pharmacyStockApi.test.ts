import { describeClient, type Row } from './apiHarness';
import { createPharmacyStockApi } from '../api/pharmacyStockApi';

type A = ReturnType<typeof createPharmacyStockApi>;
const B = '/api/v1/orders-medication';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listStockLots', call: (a) => a.listStockLots({ q: 'x', category: 'c', sort: 'expiry', lowOnly: true }), method: 'GET', path: `${B}/stock-lots?q=x&category=c&sort=expiry&lowOnly=true`, idem: false },
  { name: 'listStockLots (lowOnly false is omitted)', call: (a) => a.listStockLots({ lowOnly: false }), method: 'GET', path: `${B}/stock-lots`, idem: false },
  { name: 'receiveStock', call: (a) => a.receiveStock(body), method: 'POST', path: `${B}/stock-lots`, idem: true, body: { x: 1 } },
  { name: 'getStockLot', call: (a) => a.getStockLot('l1'), method: 'GET', path: `${B}/stock-lots/l1`, idem: false },
  { name: 'listStockMovements', call: (a) => a.listStockMovements('l1', { limit: 10 }), method: 'GET', path: `${B}/stock-lots/l1/movements?limit=10`, idem: false },
  { name: 'getStockSummary', call: (a) => a.getStockSummary('i1'), method: 'GET', path: `${B}/stock-summaries/i1`, idem: false },
  { name: 'listStockShortfalls', call: (a) => a.listStockShortfalls({ status: 'open' }), method: 'GET', path: `${B}/stock-shortfalls?status=open`, idem: false },
  { name: 'resolveStockShortfall', call: (a) => a.resolveStockShortfall('s1', body), method: 'POST', path: `${B}/stock-shortfalls/s1/resolve`, idem: false, body: { x: 1 } },
];
describeClient('pharmacy stock', (c) => createPharmacyStockApi(c), rows, { idemRetry: (a, k) => a.receiveStock(body, k) });
