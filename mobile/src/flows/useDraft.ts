import { useEffect, useRef, useState } from 'react';
import { encrypted, useApp } from '../AppProvider';
import { createDraftStore } from './drafts';
import { unsavedForms, useUnsavedGuard } from '../release/unsaved';

const store = createDraftStore(encrypted.storage);

/**
 * Form state that autosaves (debounced) to an encrypted on-device draft and restores it on the next visit. `clear()` after a successful submit.
 * `restored` is true when the form started from a saved draft (the screen says so and offers to discard it).
 */
export function useDraft<T extends object>(form: string, initial: T, delayMs = 600) {
  const { user } = useApp();
  const owner = user?.subject ?? null;
  const [value, setValue] = useState<T>(initial);
  const [restored, setRestored] = useState(false);
  const [ready, setReady] = useState(false);
  const dirty = useRef(false);
  const [guardId] = useState(() => unsavedForms.newId(form));
  const [unsaved, setUnsaved] = useState(false);
  useUnsavedGuard(guardId, unsaved); // OTA restarts wait while this form has unsaved input

  useEffect(() => {
    let live = true;
    if (!owner) { Promise.resolve().then(() => live && setReady(true)); return () => { live = false; }; }
    store.load<T>(owner, form).then((d) => {
      if (!live) return;
      if (d && !dirty.current) { setValue({ ...initial, ...d }); setRestored(true); }
      setReady(true);
    });
    return () => { live = false; };
  }, [owner, form]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!owner || !ready || !dirty.current) return;
    const h = setTimeout(() => { store.save(owner, form, value).catch(() => undefined); }, delayMs);
    return () => clearTimeout(h);
  }, [owner, form, value, ready, delayMs]);

  const update = (next: T | ((s: T) => T)) => { dirty.current = true; setUnsaved(true); setValue(next); };
  const clear = async () => { dirty.current = false; setUnsaved(false); setRestored(false); if (owner) await store.clear(owner, form).catch(() => undefined); };
  const discard = async () => { await clear(); setValue(initial); };
  return { value, update, restored, ready, clear, discard };
}
