import type { ApiClient } from '../api/client';
import type { StaffProfileView, StaffSelfUpdate } from './types';

const e = encodeURIComponent;
const base = '/api/v1/workforce';

/** Staff profile endpoints (workforce module, flag api.workforce). Writes carry If-Match (profile version) and an Idempotency-Key. */
export const staffPaths = {
  me: `${base}/staff-profiles/me`,
  myPhoto: `${base}/staff-profiles/me/photo`,
  cards: `${base}/staff-profiles`,
  profile: (id: string) => `${base}/staff-profiles/${e(id)}`,
  photo: (id: string) => `${base}/staff-profiles/${e(id)}/photo`,
};

export function staffApi(c: ApiClient) {
  return {
    me: () => c.get<StaffProfileView>(staffPaths.me),
    profile: (id: string) => c.get<StaffProfileView>(staffPaths.profile(id)),
    cards: (q?: string) => c.get<{ items: StaffProfileView[] }>(staffPaths.cards, { q, limit: 50 }),
    updateMe: (version: number, body: StaffSelfUpdate, key: string) => c.request<StaffProfileView>('PUT', staffPaths.me, { body, ifMatch: `"${version}"`, idempotencyKey: key }),
  };
}
export type StaffApi = ReturnType<typeof staffApi>;

/** Max upload size (the server re-checks and re-encodes, dropping EXIF). */
export const PHOTO_MAX_BYTES = 2 * 1024 * 1024;
export function photoTypeOf(mime: string | null | undefined, uri: string): 'image/jpeg' | 'image/png' | null {
  const m = (mime ?? '').toLowerCase();
  if (m === 'image/jpeg' || m === 'image/jpg') return 'image/jpeg';
  if (m === 'image/png') return 'image/png';
  if (!m) {
    if (/\.png$/i.test(uri)) return 'image/png';
    if (/\.jpe?g$/i.test(uri)) return 'image/jpeg';
  }
  return null;
}
