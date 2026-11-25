/**
 * "My achievements" (workforce module, flag api.mobile_practitioner): the caller's OWN recorded work as counts, and share-card snapshots.
 * Self only: no endpoint takes another person's id. Every staff role.
 */
import type { ApiClient } from '../api/client';

const e = encodeURIComponent;
export const achievementPaths = {
  summary: '/api/v1/workforce/my-achievements',
  shares: '/api/v1/workforce/my-achievements/shares',
  revoke: (id: string) => `/api/v1/workforce/my-achievements/shares/${e(id)}/revocation`,
} as const;

export type Period = 'week' | 'month' | 'quarter' | 'year';
export const PERIODS: Period[] = ['week', 'month', 'quarter', 'year'];
export const DISTINCT_PATIENTS = 'patients.distinct';
export interface Bilingual { en: string; fr: string }
export interface AchievementMetric { key: string; kind: 'action' | 'detail' | 'patients'; roles: string[]; source: string; count: number; previousCount: number }
export interface Milestone { kind: 'patients' | 'tasks' | 'streak'; threshold: number; reachedInPeriod: boolean; message: Bilingual }
export interface AchievementSummary {
  generatedAt: string; zone: string;
  period: { key: Period; from: string; to: string; previousFrom: string; previousTo: string };
  roles: string[];
  staff: { displayName: string; roleLabel: string | null; department: string | null; staffNumber: string | null } | null;
  metrics: AchievementMetric[]; distinctPatients: number; previousDistinctPatients: number; tasks: number; previousTasks: number;
  streak: { currentDays: number; activeDaysInPeriod: number }; milestones: Milestone[]; thankYou: Bilingual;
}
export interface ShareRequest { period: Period; metricKeys: string[]; includeStaffNumber: boolean; includeOrganisation: boolean; displayName?: string }
export interface AchievementShare {
  id: string; code: string; verificationUrl: string; displayName: string; nameVerified: boolean; roleLabel: string | null; department: string | null;
  staffNumber: string | null; organisationName: string | null; period: Period; periodFrom: string; periodTo: string; zone: string;
  metrics: { key: string; count: number }[]; message: Bilingual; createdAt: string; status: 'active' | 'revoked'; revokedAt: string | null; version: number;
}

export function achievementEndpoints(c: ApiClient) {
  return {
    summary: (period: Period) => c.get<AchievementSummary>(achievementPaths.summary, { period }),
    shares: () => c.get<{ items: AchievementShare[] }>(achievementPaths.shares),
    createShare: (body: ShareRequest, key: string) => c.request<AchievementShare>('POST', achievementPaths.shares, { body, idempotencyKey: key }),
    revoke: (id: string, version: number) => c.post<AchievementShare>(achievementPaths.revoke(id), undefined, { ifMatch: version }),
  };
}
