/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Gateway client: If-Match on updates, Idempotency-Key on creates; manual mobile money goes through recordPayment with proofReference.
 */
import { describe, it, expect } from 'vitest';
import { mockClient, headers } from './apiHarness';
import { createRevenueCycleApi } from '../api/revenueCycleApi';

describe('revenue cycle gateway client', () => {
  it('update sends If-Match from the version; ping posts; create sends Idempotency-Key', async () => {
    const { client, calls } = mockClient();
    const api = createRevenueCycleApi(client);
    await api.updatePaymentGateway('g/1', { version: 7, isActive: true });
    expect(calls[0].init.method).toBe('PUT');
    expect(calls[0].url).toBe('https://api.test/api/v1/revenue-cycle/payment-gateways/g%2F1');
    expect(headers(calls[0])['If-Match']).toBe('7');
    await api.pingPaymentGateway('g1');
    expect(calls[1].url).toMatch(/payment-gateways\/g1\/ping$/);
    await api.createPaymentGateway({ provider: 'MTN' } as never, 'k1');
    expect(headers(calls[2])['Idempotency-Key']).toBe('k1');
  });
  it('manual mobile-money entry is a payment with proofReference (main money rules), not a gateway log', async () => {
    const { client, calls } = mockClient();
    const api = createRevenueCycleApi(client);
    await api.recordPayment('inv1', { amount: 5000, method: 'mobile_money', provider: 'MTN', reference: 'TX1', proofReference: 'SMS 123' }, 'k2');
    expect(calls[0].url).toMatch(/invoices\/inv1\/payments$/);
    expect(headers(calls[0])['Idempotency-Key']).toBe('k2');
    expect(JSON.parse(calls[0].init.body as string)).toMatchObject({ method: 'mobile_money', reference: 'TX1', proofReference: 'SMS 123' });
  });
});
