/** Shell endpoints (platform module, flag api.mobile_practitioner; app-config is public). */
import type { ApiClient } from '../api/client';
import { parseAppConfig, type MobileAppConfig } from './version';

export const shellPaths = {
  appConfig: '/api/v1/platform/app-config/mobile',
  policy: '/api/v1/platform/my-policy-acceptance',
  privacyRequests: '/api/v1/platform/my-privacy-requests',
  facilities: '/api/v1/platform/my-facilities',
} as const;

export interface PolicyStatus { audience: 'staff' | 'patient'; currentVersion: string; policyUrl: string | null; acceptedVersion: string | null; acceptedAt: string | null; accepted: boolean }
export type PrivacyType = 'export' | 'deletion';
export interface PrivacyRequest { id: string; type: PrivacyType; status: 'received' | 'in_progress' | 'completed' | 'rejected'; note: string | null; createdAt: string; updatedAt: string; version: number }
/** publicCode = public facility ID <TYPE>-<CC>-<CODE> (e.g. PHA-CM-1HSMN4), shown next to the name; null on older servers. */
export interface FacilityName { facilityId: string; name: string; publicCode?: string | null }

export function shellApi(c: ApiClient) {
  return {
    appConfig: async (): Promise<MobileAppConfig | null> => parseAppConfig(await c.get<unknown>(shellPaths.appConfig)),
    policy: () => c.get<PolicyStatus>(shellPaths.policy),
    accept: (version: string, appVersion: string | null) => c.post<PolicyStatus>(shellPaths.policy, { version, ...(appVersion ? { appVersion } : {}) }),
    privacyRequests: async () => (await c.get<{ items: PrivacyRequest[] }>(shellPaths.privacyRequests)).items ?? [],
    requestPrivacy: (type: PrivacyType, note: string | null, idempotencyKey: string) =>
      c.create<PrivacyRequest>(shellPaths.privacyRequests, { type, ...(note?.trim() ? { note: note.trim().slice(0, 500) } : {}) }, idempotencyKey),
    facilities: async () => (await c.get<{ items: FacilityName[] }>(shellPaths.facilities)).items ?? [],
  };
}
export type ShellApi = ReturnType<typeof shellApi>;

/** The name to show for a facility id: the server's display name, else the id (never invented). '*' and null mean every facility. */
export function facilityLabel(id: string | null, names: FacilityName[] | undefined, all: string): string {
  if (!id || id === '*') return all;
  return names?.find((f) => f.facilityId === id)?.name ?? id;
}

/** What the header shows: the selected facility, else the only one the user has, else nothing. */
export function headerFacility(selected: string | null, allowed: string[], names: FacilityName[] | undefined): string | null {
  const real = allowed.filter((f) => f !== '*');
  const id = selected ?? (real.length === 1 && !allowed.includes('*') ? real[0]! : null);
  return id ? facilityLabel(id, names, '') : null;
}
