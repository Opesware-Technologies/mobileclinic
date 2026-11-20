/**
 * C-17: freshness of cached lists. Every list shows "Updated hh:mm"; it is marked stale when the device is offline or the data is older than
 * STALE_AFTER_MINUTES. N is a product decision, not a clinical number: configurable with EXPO_PUBLIC_STALE_AFTER_MINUTES (default 5, verification required).
 */
export const STALE_AFTER_MINUTES = (() => {
  const v = Number(process.env.EXPO_PUBLIC_STALE_AFTER_MINUTES);
  return Number.isFinite(v) && v > 0 ? v : 5;
})();

export interface Freshness { updatedAt: number; label: string; stale: boolean; ageMinutes: number; reason: 'offline' | 'old' | null }

export function freshness(updatedAt: number, nowMs: number, online: boolean, staleAfterMinutes = STALE_AFTER_MINUTES): Freshness | null {
  if (!updatedAt) return null;
  const ageMinutes = Math.max(0, Math.floor((nowMs - updatedAt) / 60_000));
  const d = new Date(updatedAt);
  const label = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  const reason = !online ? 'offline' : ageMinutes >= staleAfterMinutes ? 'old' : null;
  return { updatedAt, label, stale: reason !== null, ageMinutes, reason };
}
