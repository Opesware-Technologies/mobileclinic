/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Keeps the current screen in the URL hash (#/<screen>) so deep links, back/forward and refresh keep the screen.
 * Developed by Opes Health Systems
 */
import { useCallback, useEffect, useState } from 'react';
import { TAB_BY_ID, canonicalTab } from './tabs';

export const BRAND = 'Medicabria';

export function tabFromHash(hash: string): string {
  const raw = hash.replace(/^#\/?/, '').split(/[?#]/)[0];
  try {
    return decodeURIComponent(raw).trim();
  } catch {
    return raw.trim();
  }
}

export function hashForTab(tab: string): string {
  return `#/${encodeURIComponent(tab)}`;
}

export function tabLabel(tab: string, language: string): string {
  const def = TAB_BY_ID[canonicalTab(tab)];
  if (!def) return tab;
  return language === 'fr' ? def.fr : def.en;
}

export function documentTitle(label: string): string {
  return label ? `${label} · ${BRAND}` : BRAND;
}

/** Screen state backed by the URL hash. navigate() pushes a history entry; replace() does not. */
export function useHashTab(): { tab: string; navigate: (tab: string) => void; replace: (tab: string) => void } {
  const [tab, setTab] = useState<string>(() => (typeof window === 'undefined' ? '' : tabFromHash(window.location.hash)));
  useEffect(() => {
    const onChange = () => setTab(tabFromHash(window.location.hash));
    window.addEventListener('hashchange', onChange);
    window.addEventListener('popstate', onChange);
    return () => {
      window.removeEventListener('hashchange', onChange);
      window.removeEventListener('popstate', onChange);
    };
  }, []);
  const navigate = useCallback((next: string) => {
    if (tabFromHash(window.location.hash) === next) return;
    window.history.pushState(null, '', hashForTab(next));
    setTab(next);
  }, []);
  const replace = useCallback((next: string) => {
    window.history.replaceState(null, '', hashForTab(next));
    setTab(next);
  }, []);
  return { tab, navigate, replace };
}
