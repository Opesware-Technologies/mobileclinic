/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the patient_engagement module (/api/v1/patient-engagement: chat messages, notification templates, notifications).
 * NOT wired into any screen: components keep using the offline store until api.patient_engagement is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type ChatMessage = S['ChatMessage'];
export type ChatMessagePage = S['ChatMessagePage'];
export type ChatMessageRequest = S['ChatMessageRequest'];
export type NotificationTemplate = S['NotificationTemplate'];
export type NotificationTemplatePage = S['NotificationTemplatePage'];
export type NotificationTemplateRequest = S['NotificationTemplateRequest'];
export type NotificationLog = S['NotificationLog'];
export type NotificationLogPage = S['NotificationLogPage'];
export type NotificationDispatchRequest = S['NotificationDispatchRequest'];

export function createEngagementApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/patient-engagement');
  return {
    listChatMessages: (o: ListOptions & { channelId?: string } = {}) => m.get<ChatMessagePage>('/messages', o),
    sendChatMessage: (input: ChatMessageRequest) => m.post<ChatMessage>('/messages', input),
    listNotificationTemplates: (o: ListOptions & { category?: string; active?: boolean } = {}) => m.get<NotificationTemplatePage>('/notification-templates', o),
    registerNotificationTemplate: (input: NotificationTemplateRequest, key?: string) => m.create<NotificationTemplate>('/notification-templates', input, key),
    getNotificationTemplate: (id: string) => m.get<NotificationTemplate>(`/notification-templates/${enc(id)}`),
    listNotifications: (o: ListOptions & { patientId?: string; status?: string } = {}) => m.get<NotificationLogPage>('/notifications', o),
    /** Queues a notification; delivery depends on the configured gateway (the server never reports an unsent message as sent). */
    dispatchNotification: (input: NotificationDispatchRequest, key?: string) => m.create<NotificationLog>('/notifications', input, key),
    getNotification: (id: string) => m.get<NotificationLog>(`/notifications/${enc(id)}`),
  };
}
