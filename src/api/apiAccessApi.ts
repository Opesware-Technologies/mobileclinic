/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed clients for API clients/keys (/api/v1/platform/api-clients, api-keys; flag api.keys) and webhook subscriptions/deliveries
 * (/api/v1/platform/webhooks; flag api.webhooks). The full API key and the webhook signing secret are returned ONCE by the server;
 * callers must show them once and never log or persist them. Types come from the generated contract.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ApiClient = S['ApiClient'];
export type ApiClientPage = S['ApiClientPage'];
export type ApiClientRequest = S['ApiClientRequest'];
export type ApiKeyView = S['ApiKeyView'];
export type ApiKeyPage = S['ApiKeyPage'];
export type ApiKeyRequest = S['ApiKeyRequest'];
export type ApiKeyScope = S['ApiKeyScope'];
export type ApiKeyIssued = S['ApiKeyIssued'];
export type ApiKeyRotateRequest = S['ApiKeyRotateRequest'];
export type WebhookSubscription = S['WebhookSubscription'];
export type WebhookSubscriptionPage = S['WebhookSubscriptionPage'];
export type WebhookSubscriptionRequest = S['WebhookSubscriptionRequest'];
export type WebhookSubscriptionCreated = S['WebhookSubscriptionCreated'];
export type WebhookDelivery = S['WebhookDelivery'];
export type WebhookDeliveryPage = S['WebhookDeliveryPage'];
export type WebhookEventTypes = S['WebhookEventTypes'];

export function createApiKeysApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform');
  return {
    listClients: (o: ListOptions = {}) => m.get<ApiClientPage>('/api-clients', o),
    createClient: (input: ApiClientRequest) => m.post<ApiClient>('/api-clients', input),
    revokeClient: (id: string) => m.post<ApiClient>(`/api-clients/${enc(id)}/revoke`),
    listKeys: (clientId: string, o: ListOptions = {}) => m.get<ApiKeyPage>(`/api-clients/${enc(clientId)}/keys`, o),
    /** Response holds the full key ONCE. */
    issueKey: (clientId: string, input: ApiKeyRequest) => m.post<ApiKeyIssued>(`/api-clients/${enc(clientId)}/keys`, input),
    revokeKey: (id: string) => m.post<ApiKeyView>(`/api-keys/${enc(id)}/revoke`),
    /** Response holds the successor's full key ONCE. */
    rotateKey: (id: string, input: ApiKeyRotateRequest = {}) => m.post<ApiKeyIssued>(`/api-keys/${enc(id)}/rotate`, input),
  };
}

export function createWebhooksApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/webhooks');
  return {
    listEventTypes: () => m.get<WebhookEventTypes>('/event-types'),
    listSubscriptions: (o: ListOptions = {}) => m.get<WebhookSubscriptionPage>('/subscriptions', o),
    /** Idempotency-Key required; response holds the signing secret ONCE. */
    createSubscription: (input: WebhookSubscriptionRequest, key?: string) => m.create<WebhookSubscriptionCreated>('/subscriptions', input, key),
    updateSubscription: (id: string, input: WebhookSubscriptionRequest) => m.put<WebhookSubscription>(`/subscriptions/${enc(id)}`, input),
    /** Response holds the new secret ONCE. */
    rotateSecret: (id: string) => m.post<WebhookSubscriptionCreated>(`/subscriptions/${enc(id)}/rotate-secret`),
    listDeliveries: (o: ListOptions & { subscriptionId?: string; status?: string } = {}) => m.get<WebhookDeliveryPage>('/deliveries', o),
    redeliver: (id: string) => m.post<WebhookDelivery>(`/deliveries/${enc(id)}/redeliver`),
  };
}
