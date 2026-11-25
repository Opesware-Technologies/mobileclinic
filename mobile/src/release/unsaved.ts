/**
 * App-wide registry of forms with unsaved input. useDraft (src/flows/useDraft.ts) marks its form dirty on the first edit and clean after
 * submit/discard/unmount; screens without drafts can call useUnsavedGuard(dirty). The update banner reads count() so an OTA restart never
 * interrupts an unsaved form.
 */
import { useEffect, useSyncExternalStore } from 'react';

const dirty = new Set<string>();
const listeners = new Set<() => void>();
let seq = 0;
const emit = () => listeners.forEach((l) => l());

export const unsavedForms = {
  set(id: string, isDirty: boolean) {
    const had = dirty.has(id);
    if (isDirty) dirty.add(id); else dirty.delete(id);
    if (had !== isDirty) emit();
  },
  count: () => dirty.size,
  subscribe(fn: () => void) { listeners.add(fn); return () => { listeners.delete(fn); }; },
  /** test helper */
  reset() { dirty.clear(); emit(); },
  newId: (name: string) => `${name}#${++seq}`,
};

export function useUnsavedCount(): number {
  return useSyncExternalStore(unsavedForms.subscribe, unsavedForms.count, unsavedForms.count);
}

/** Marks the calling screen's form as unsaved while `isDirty` is true; cleared on unmount. */
export function useUnsavedGuard(id: string, isDirty: boolean) {
  useEffect(() => {
    unsavedForms.set(id, isDirty);
    return () => unsavedForms.set(id, false);
  }, [id, isDirty]);
}
