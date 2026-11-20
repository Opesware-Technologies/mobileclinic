/**
 * Form drafts kept on the device so a long form survives an app switch or crash. Stored through the app's ENCRYPTED storage (AES-256-GCM, key in
 * SecureStore) under `mb.draft.<user>.<form>`: the `mb.` prefix means sign-out / wipe deletes them with the rest of the cached data. A draft older than
 * maxAgeMs reads as absent. Never sent anywhere.
 */
import type { KeyValueStorage } from '../offline/queue';

export const DRAFT_MAX_AGE_MS = 24 * 60 * 60 * 1000;
export const draftKey = (owner: string, form: string) => `mb.draft.${owner}.${form}`;

export function createDraftStore(storage: KeyValueStorage, now: () => number = Date.now, maxAgeMs = DRAFT_MAX_AGE_MS) {
  return {
    async load<T>(owner: string, form: string): Promise<T | null> {
      try {
        const raw = await storage.getItem(draftKey(owner, form));
        if (!raw) return null;
        const d = JSON.parse(raw) as { savedAt: number; value: T };
        if (typeof d?.savedAt !== 'number' || now() - d.savedAt > maxAgeMs) { await storage.removeItem(draftKey(owner, form)); return null; }
        return d.value;
      } catch { return null; }
    },
    async save<T>(owner: string, form: string, value: T): Promise<void> {
      await storage.setItem(draftKey(owner, form), JSON.stringify({ savedAt: now(), value }));
    },
    async clear(owner: string, form: string): Promise<void> { await storage.removeItem(draftKey(owner, form)); },
  };
}
export type DraftStore = ReturnType<typeof createDraftStore>;
