import { describeClient, type Row } from './apiHarness';
import { createEngagementApi } from '../api/engagementApi';

type A = ReturnType<typeof createEngagementApi>;
const B = '/api/v1/patient-engagement';
const body = { x: 1 } as never;
const rows: Row<A>[] = [
  { name: 'listChatMessages', call: (a) => a.listChatMessages({ channelId: 'ch' }), method: 'GET', path: `${B}/messages?channelId=ch`, idem: false },
  { name: 'sendChatMessage', call: (a) => a.sendChatMessage(body), method: 'POST', path: `${B}/messages`, idem: false, body: { x: 1 } },
  { name: 'listNotificationTemplates', call: (a) => a.listNotificationTemplates({ category: 'c', active: false }), method: 'GET', path: `${B}/notification-templates?category=c&active=false`, idem: false },
  { name: 'registerNotificationTemplate', call: (a) => a.registerNotificationTemplate(body), method: 'POST', path: `${B}/notification-templates`, idem: true, body: { x: 1 } },
  { name: 'getNotificationTemplate', call: (a) => a.getNotificationTemplate('t1'), method: 'GET', path: `${B}/notification-templates/t1`, idem: false },
  { name: 'listNotifications', call: (a) => a.listNotifications({ patientId: 'p', status: 'queued' }), method: 'GET', path: `${B}/notifications?patientId=p&status=queued`, idem: false },
  { name: 'dispatchNotification', call: (a) => a.dispatchNotification(body), method: 'POST', path: `${B}/notifications`, idem: true, body: { x: 1 } },
  { name: 'getNotification', call: (a) => a.getNotification('n1'), method: 'GET', path: `${B}/notifications/n1`, idem: false },
];
describeClient('engagement', (c) => createEngagementApi(c), rows, { idemRetry: (a, k) => a.dispatchNotification(body, k) });
