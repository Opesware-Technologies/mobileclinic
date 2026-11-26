/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the signed-in staff member's own notification feed (/api/v1/platform/my-notifications). Server rules: every staff
 * login role, own feed only, flag api.mobile_practitioner (OFF => 404). Marking read is idempotent; If-Match is optional (412 on mismatch).
 */
import type { components } from './generated/opes-v1';
import type { ApiModule } from './opesClient';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type StaffNotification = S['StaffNotification'];
export type StaffNotificationPage = S['StaffNotificationPage'];

/** The server switch of the feed (not in the generated ApiModule union yet; the flag resolver keeps any key the server sends). */
export const NOTIFICATIONS_FLAG = 'mobile_practitioner' satisfies ApiModule;

const B = '/api/v1/platform';

export function createNotificationsApi(client: Client) {
  const m = moduleCalls(client, B);
  return {
    /** Newest first; `unread` on the page is the caller's total unread count. */
    list: (o: ListOptions & { unread?: boolean } = {}) => m.get<StaffNotificationPage>('/my-notifications', o),
    markRead: (id: string, version?: number) =>
      client.call<StaffNotification>('POST', `${B}/my-notifications/${enc(id)}/read`, undefined, version === undefined ? {} : { 'If-Match': String(version) }),
  };
}
export type NotificationsApi = ReturnType<typeof createNotificationsApi>;
