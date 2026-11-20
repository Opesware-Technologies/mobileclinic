/** Force-update and maintenance decisions from GET /api/v1/platform/app-config/mobile (public, configuration only, no PHI). */
export interface MobileAppConfig {
  minVersion: string;
  latestVersion: string;
  maintenance: boolean;
  maintenanceMessage: { en?: string; fr?: string } | null;
  storeUrlIos: string | null;
  storeUrlAndroid: string | null;
}

export type AppState = 'ok' | 'updateAvailable' | 'updateRequired' | 'maintenance';

/** Compares dotted numeric versions ("1.2" == "1.2.0"); a non-numeric part counts as 0. */
export function compareVersions(a: string, b: string): number {
  const pa = a.split('.').map((x) => parseInt(x, 10) || 0);
  const pb = b.split('.').map((x) => parseInt(x, 10) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] ?? 0) - (pb[i] ?? 0);
    if (d !== 0) return d < 0 ? -1 : 1;
  }
  return 0;
}

/** Maintenance wins over a required update (the server is down either way); unknown config (offline, old server) never blocks. */
export function appStateFor(cfg: MobileAppConfig | null | undefined, current: string): AppState {
  if (!cfg) return 'ok';
  if (cfg.maintenance) return 'maintenance';
  if (cfg.minVersion && compareVersions(current, cfg.minVersion) < 0) return 'updateRequired';
  if (cfg.latestVersion && compareVersions(current, cfg.latestVersion) < 0) return 'updateAvailable';
  return 'ok';
}

/** Loose parse: a malformed body is treated as "no config" so a broken server never locks users out. */
export function parseAppConfig(raw: unknown): MobileAppConfig | null {
  if (!raw || typeof raw !== 'object') return null;
  const r = raw as Record<string, unknown>;
  const ver = (v: unknown) => (typeof v === 'string' && /^\d{1,4}(\.\d{1,4}){0,2}$/.test(v) ? v : '');
  const str = (v: unknown) => (typeof v === 'string' && v.trim() ? v : null);
  const msg = r.maintenanceMessage && typeof r.maintenanceMessage === 'object' ? r.maintenanceMessage as Record<string, unknown> : null;
  return {
    minVersion: ver(r.minVersion), latestVersion: ver(r.latestVersion), maintenance: r.maintenance === true,
    maintenanceMessage: msg ? { en: str(msg.en) ?? undefined, fr: str(msg.fr) ?? undefined } : null,
    storeUrlIos: str(r.storeUrlIos), storeUrlAndroid: str(r.storeUrlAndroid),
  };
}
