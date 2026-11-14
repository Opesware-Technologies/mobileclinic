import { describeClient, type Row } from './apiHarness';
import { createPublicHealthApi } from '../api/publicHealthApi';

type A = ReturnType<typeof createPublicHealthApi>;
const B = '/api/v1/public-health';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listPublicHealthAlerts', call: (a) => a.listPublicHealthAlerts({ category: 'c', severity: 's', region: 'r' }), method: 'GET', path: `${B}/public-health-alerts?category=c&severity=s&region=r`, idem: false },
  { name: 'createPublicHealthAlert', call: (a) => a.createPublicHealthAlert(body), method: 'POST', path: `${B}/public-health-alerts`, idem: true, body: { x: 1 } },
  { name: 'getPublicHealthAlert', call: (a) => a.getPublicHealthAlert('a1'), method: 'GET', path: `${B}/public-health-alerts/a1`, idem: false },
];
describeClient('public health', (c) => createPublicHealthApi(c), rows, { idemRetry: (a, k) => a.createPublicHealthAlert(body, k) });
