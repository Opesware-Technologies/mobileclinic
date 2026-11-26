/** Emergency codes (pure): role and flag gating, raise validation, display text. The tenant catalogue defines every meaning; nothing is built in. */
import { ApiProblem } from '../api/problem';
import type { EmergencyBroadcast, EmergencyCode } from '../api/endpoints';
import type { Lang } from '../i18n';
import { facilityLabel, type FacilityName } from '../shell/api';

/** The module flag (api.hospital_operations) is off, or the server predates emergency codes: the feature is hidden, never an error. */
export const isFeatureOff = (e: unknown) => e instanceof ApiProblem && (e.status === 404 || e.status === 501);

/** Codes this person may raise: enabled, and one of their roles is in the code's triggerRoles. */
export function raisableCodes(codes: readonly EmergencyCode[] | undefined, roles: readonly string[]): EmergencyCode[] {
  return (codes ?? []).filter((c) => c.enabled && c.triggerRoles.some((r) => roles.includes(r)));
}

export const LOCATION_MAX = 200;
export type RaiseError = 'code' | 'facility' | 'location' | null;
/** Location is a place only (ward, room, bed area); the server refuses any other field. */
export function validateRaise(v: { codeId: string | null; facilityId: string | null; locationText: string }): RaiseError {
  if (!v.codeId) return 'code';
  if (!v.facilityId || v.facilityId === '*') return 'facility';
  const loc = v.locationText.trim();
  if (!loc || loc.length > LOCATION_MAX) return 'location';
  return null;
}
/** The exact request body: { facilityId, locationText } and nothing else (no patient data can be sent). */
export const raiseBody = (facilityId: string, locationText: string) => ({ facilityId, locationText: locationText.trim() });

export const codeLabel = (c: Pick<EmergencyCode, 'labelEn' | 'labelFr'>, lang: Lang) => (lang === 'fr' ? c.labelFr : c.labelEn) || c.labelEn;
export const codeResponse = (c: Pick<EmergencyBroadcast, 'responseEn' | 'responseFr'>, lang: Lang) => ((lang === 'fr' ? c.responseFr : c.responseEn) || c.responseEn || '').trim();

/** Active first, then not yet acknowledged by me, then newest. */
export function sortBroadcasts(items: readonly EmergencyBroadcast[] | undefined): EmergencyBroadcast[] {
  return [...(items ?? [])].filter((b) => b.status === 'active')
    .sort((a, b) => Number(a.acknowledgedByMe) - Number(b.acknowledgedByMe) || b.raisedAt.localeCompare(a.raisedAt));
}

export const EM_ACTIVE_KEY = 'emergencyActive';

/**
 * Active broadcasts across ALL the caller's authorised facilities: never filtered by the selected facility, so an emergency at
 * facility B is shown (with its facility name) while facility A is selected, e.g. when opened from B's push.
 */
export function activeBroadcastsQuery(ep: { emergencyActive: (facilityId?: string) => Promise<{ items: EmergencyBroadcast[] }> }) {
  return { queryKey: [EM_ACTIVE_KEY], queryFn: () => ep.emergencyActive(undefined) };
}

/** Facility name shown on each card (resolved per broadcast, whatever facility is selected). */
export function broadcastFacilityName(b: Pick<EmergencyBroadcast, 'facilityId'>, names: FacilityName[] | undefined): string {
  return facilityLabel(b.facilityId, names, '');
}

