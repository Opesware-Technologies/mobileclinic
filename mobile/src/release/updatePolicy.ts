/**
 * Over-the-air update policy (framework-free, unit-tested). The app checks on launch and when it returns to the foreground (throttled),
 * downloads in the background, and only OFFERS a restart. The restart itself is held back while:
 *  - a form has unsaved input (useDraft dirty / useUnsavedGuard), or
 *  - offline writes are being replayed, or are still pending while online (they would replay right after the restart, but a restart in
 *    the middle of a replay could lose the response of an in-flight request; the Idempotency-Key makes that safe, we still wait).
 */
export const CHECK_THROTTLE_MS = 30 * 60 * 1000;
/** "Later" hides the banner for this long (it comes back on the next foreground after that). */
export const SNOOZE_MS = 4 * 60 * 60 * 1000;

export type UpdatePhase = 'idle' | 'checking' | 'downloading' | 'ready' | 'error';

export interface CheckInput { now: number; lastCheckAt: number | null; phase: UpdatePhase; enabled: boolean; online: boolean; force?: boolean }

/** Whether to ask the update server now. */
export function shouldCheck({ now, lastCheckAt, phase, enabled, online, force }: CheckInput): boolean {
  if (!enabled || !online) return false;
  if (phase === 'checking' || phase === 'downloading' || phase === 'ready') return false;
  if (force) return true;
  return lastCheckAt === null || now - lastCheckAt >= CHECK_THROTTLE_MS;
}

export interface RestartInput { phase: UpdatePhase; unsavedForms: number; replaying: boolean; pendingWrites: number; online: boolean }
export type RestartBlock = 'notReady' | 'unsaved' | 'syncing' | null;

/** Why a restart must wait right now (null = safe to restart). */
export function restartBlock({ phase, unsavedForms, replaying, pendingWrites, online }: RestartInput): RestartBlock {
  if (phase !== 'ready') return 'notReady';
  if (unsavedForms > 0) return 'unsaved';
  if (replaying || (online && pendingWrites > 0)) return 'syncing';
  return null;
}

export interface BannerInput extends RestartInput { snoozedUntil: number | null; now: number }

/**
 * Show the "Update ready" banner? Never while a form has unsaved input (no prompt to leave a form half-done); hidden while snoozed.
 * During a sync it shows, but its Restart action is held (restartBlock = 'syncing') until the queue settles.
 */
export function showBanner(i: BannerInput): boolean {
  if (i.phase !== 'ready' || i.unsavedForms > 0) return false;
  return !(i.snoozedUntil !== null && i.now < i.snoozedUntil);
}

export interface ManifestRelease { version: string | null; en: string[]; fr: string[] }

/** Reads `extra.release` (set by app.config.ts from CHANGELOG.md) out of an expo-updates manifest of either shape (expo or eas). */
export function releaseFromManifest(manifest: unknown): ManifestRelease | null {
  const m = manifest as Record<string, unknown> | null | undefined;
  if (!m || typeof m !== 'object') return null;
  const extra = (m.extra ?? {}) as Record<string, unknown>;
  const client = (extra.expoClient ?? m) as Record<string, unknown>;
  const rel = ((client.extra ?? {}) as Record<string, unknown>).release as Record<string, unknown> | undefined;
  if (!rel || typeof rel !== 'object') return null;
  const list = (x: unknown) => (Array.isArray(x) ? x.filter((s): s is string => typeof s === 'string') : []);
  return { version: typeof rel.version === 'string' ? rel.version : null, en: list(rel.en), fr: list(rel.fr) };
}

/** What's new after an update applied: show once per update id, never on a fresh install or on the embedded bundle. */
export function shouldShowWhatsNew(currentUpdateId: string | null, lastSeenUpdateId: string | null | undefined, isEmbedded: boolean): boolean {
  if (!currentUpdateId || isEmbedded) return false;
  if (lastSeenUpdateId === undefined) return false; // storage not read yet
  return lastSeenUpdateId !== currentUpdateId && lastSeenUpdateId !== null;
}
