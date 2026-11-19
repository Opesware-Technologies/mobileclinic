/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Inline field errors: aria-invalid + a message under the field (aria-describedby), and focus on the first invalid field
 * in DOM order. Replaces silent early returns in forms.
 */
import React, { useCallback, useId, useRef, useState } from 'react';

export type FieldErrors = Record<string, string | null | undefined>;

export function useFieldErrors() {
  const prefix = useId();
  const [errors, setErrors] = useState<Record<string, string>>({});
  const rootRef = useRef<HTMLElement | null>(null);
  const errId = (name: string) => `${prefix}-${name}-err`;

  const fieldProps = useCallback((name: string) => ({
    'data-field': name,
    'aria-invalid': errors[name] ? true : undefined,
    'aria-describedby': errors[name] ? errId(name) : undefined,
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }), [errors, prefix]);

  /** Sets errors (falsy entries are dropped); focuses the first invalid field. Returns true when valid. */
  const validate = useCallback((candidate: FieldErrors): boolean => {
    const clean: Record<string, string> = {};
    for (const [k, v] of Object.entries(candidate)) if (v) clean[k] = v;
    setErrors(clean);
    const names = Object.keys(clean);
    if (names.length === 0) return true;
    const scope: ParentNode = rootRef.current ?? document;
    const first = Array.from(scope.querySelectorAll<HTMLElement>('[data-field]')).find((el) => names.includes(el.getAttribute('data-field') ?? ''));
    first?.focus();
    return false;
  }, []);

  const clearField = useCallback((name: string) => setErrors((e) => {
    if (!e[name]) return e;
    const n = { ...e }; delete n[name]; return n;
  }), []);
  const clearAll = useCallback(() => setErrors({}), []);

  const ErrorFor: React.FC<{ name: string }> = ({ name }) =>
    errors[name] ? <p id={errId(name)} role="alert" className="mt-1 text-xs text-red-700">{errors[name]}</p> : null;

  return { errors, fieldProps, validate, clearField, clearAll, ErrorFor, rootRef };
}

/** Required-field message, EN/FR. */
export const requiredMsg = (language?: string) => (language === 'fr' ? 'Ce champ est obligatoire.' : 'This field is required.');
