/**
 * S-01: what happens to on-device patient data when a session ends (framework-free, unit-tested).
 *
 * Every transition OUT of `signedIn` (lock, auto-lock, background lock, refresh failure, sign-out) and every cold start that does not
 * begin signed in wipes the read cache: in-memory TanStack cache, the persisted encrypted cache and its key. A sign-in under a
 * different subject than the previous one wipes again before the new user's queries run.
 *
 * The offline write queue is NOT part of that wipe: unsynced clinical writes (vitals, eMAR) are kept encrypted under a per-user key and
 * are only destroyed when that user explicitly confirms discarding them (sign-out / switch user dialog). They replay under that user's
 * token only (queue is per subject).
 */
import type { SessionStatus } from './session';

export interface GuardDeps {
  /** queryClient.clear() */
  clearMemory(): void;
  /** persister.removeClient() + encrypted cache wipe (destroys the cache key). */
  wipeCache(): Promise<void>;
  /** Called on every end of a session (not on cold start); e.g. local push unregistration. */
  onSessionEnded?(reason: 'locked' | 'signedOut'): Promise<void> | void;
}

export function createSessionGuard(d: GuardDeps) {
  let prev: SessionStatus = 'loading';
  let lastSubject: string | null = null;
  let running: Promise<void> = Promise.resolve();
  const chain = (f: () => Promise<void> | void) => { running = running.then(f, f).catch(() => undefined); return running; };

  return {
    /** Feed every session status change (and the current subject). Returns once the wipe for this transition finished. */
    onChange(status: SessionStatus, subject: string | null): Promise<void> {
      const from = prev;
      prev = status;
      if (status === 'signedIn') {
        if (subject && lastSubject && subject !== lastSubject) {
          lastSubject = subject;
          return chain(async () => { d.clearMemory(); await d.wipeCache(); });
        }
        if (subject) lastSubject = subject;
        return running;
      }
      if (status === 'loading' || status === from) return running;
      const ended = from === 'signedIn';
      return chain(async () => {
        d.clearMemory();
        await d.wipeCache();
        if (ended) await d.onSessionEnded?.(status === 'locked' ? 'locked' : 'signedOut');
      });
    },
    /** Current wipe (tests / sign-out awaits it). */
    settled: () => running,
  };
}
export type SessionGuard = ReturnType<typeof createSessionGuard>;

/** Storage name of a user's offline queue (must match createWriteQueue's key) and the SecureStore key that encrypts it. */
export const queueEntry = (subject: string) => `mb.queue.${subject}`;
export const queueKeyName = (entry: string) => `mb.qkey.${entry.slice('mb.queue.'.length).replace(/[^A-Za-z0-9._-]/g, '_')}`;
