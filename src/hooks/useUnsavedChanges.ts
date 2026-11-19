/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Draft-loss protection shared by every data-entry form.
 *  - useUnsavedChanges(dirty): while `dirty`, closing/reloading the browser tab shows the browser's "leave site?" prompt
 *    (beforeunload) and the form is registered as having unsaved changes.
 *  - confirmDiscard(): call before an in-app action that would throw the draft away (switching patient, closing a modal,
 *    switching an inner tab). Returns true when it is safe to continue (nothing dirty, or the user confirmed).
 *  - hasUnsavedChanges() / confirmDiscardChanges(): app-wide, for navigation owned elsewhere (sidebar tab switch).
 */
import { useCallback, useEffect, useRef } from 'react';

const dirtyForms = new Map<symbol, () => boolean>();

export function discardMessage(language?: string): string {
  return language === 'fr'
    ? 'Des modifications non enregistrées seront perdues. Les abandonner ?'
    : 'You have unsaved changes that will be lost. Discard them?';
}

/** True when any mounted form registered through useUnsavedChanges is dirty. */
export function hasUnsavedChanges(): boolean {
  for (const isDirty of dirtyForms.values()) if (isDirty()) return true;
  return false;
}

/** App-wide guard for navigation (e.g. sidebar tab switch): true when nothing is dirty or the user agreed to discard. */
export function confirmDiscardChanges(language?: string): boolean {
  if (!hasUnsavedChanges()) return true;
  return typeof window === 'undefined' || typeof window.confirm !== 'function' ? true : window.confirm(discardMessage(language));
}

export interface UnsavedChanges {
  /** True when it is safe to drop the draft (not dirty, or the user confirmed the discard). */
  confirmDiscard: () => boolean;
}

export function useUnsavedChanges(dirty: boolean, options: { language?: string } = {}): UnsavedChanges {
  const dirtyRef = useRef(dirty);
  dirtyRef.current = dirty;
  const lang = options.language;

  useEffect(() => {
    const id = Symbol('form');
    dirtyForms.set(id, () => dirtyRef.current);
    return () => { dirtyForms.delete(id); };
  }, []);

  useEffect(() => {
    if (!dirty || typeof window === 'undefined') return undefined;
    const onBeforeUnload = (e: BeforeUnloadEvent) => {
      e.preventDefault();
      // Legacy browsers need a returnValue; the text itself is not shown by modern browsers.
      e.returnValue = discardMessage(lang);
      return e.returnValue;
    };
    window.addEventListener('beforeunload', onBeforeUnload);
    return () => window.removeEventListener('beforeunload', onBeforeUnload);
  }, [dirty, lang]);

  const confirmDiscard = useCallback(() => {
    if (!dirtyRef.current) return true;
    return typeof window.confirm !== 'function' ? true : window.confirm(discardMessage(lang));
  }, [lang]);

  return { confirmDiscard };
}

/** Dirty = any value differs from its baseline (empty string, false, [] count as "nothing typed"). */
export function isDraftDirty(values: Record<string, unknown>, baseline: Record<string, unknown> = {}): boolean {
  return Object.keys(values).some((k) => {
    const v = values[k];
    const b = baseline[k];
    if (b !== undefined) return JSON.stringify(v) !== JSON.stringify(b);
    if (v === undefined || v === null || v === '' || v === false) return false;
    if (Array.isArray(v)) return v.length > 0;
    return true;
  });
}
