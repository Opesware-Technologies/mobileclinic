/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Keeps the current screen in the URL path (/<screen>, no hash) so deep links, back/forward and refresh keep the screen.
 * Developed by Opes Health Systems
 */
import { useCallback, useEffect, useState } from 'react';
import { TAB_BY_ID, canonicalTab } from './tabs';

export const BRAND = 'Medicabria';

/** First path segments that belong to the server or to other public pages, never to a screen. */
export const RESERVED_PATHS: readonly string[] = ['verify', 'api', 'auth', 'actuator', 'assets', 'platform', 'signup'];

function decode(raw: string): string {
  try {
    return decodeURIComponent(raw).trim();
  } catch {
    return raw.trim();
  }
}

export function isReservedPath(pathname: string): boolean {
  const first = pathname.split(/[?#]/)[0].replace(/^\/+/, '').split('/')[0].toLowerCase();
  return RESERVED_PATHS.includes(first);
}

/** Screen id from a URL path (/<screen>). Query string and fragment are ignored; reserved paths give ''. */
export function tabFromPath(pathname: string): string {
  if (isReservedPath(pathname)) return '';
  const raw = pathname.split(/[?#]/)[0].replace(/^\/+/, '').replace(/\/+$/, '');
  if (raw === 'index.html') return '';
  return decode(raw);
}

export function pathForTab(tab: string): string {
  return `/${encodeURIComponent(tab)}`;
}

/** Screen id from a legacy hash URL (#/<screen>). Only used to migrate old links to the path form. */
export function tabFromHash(hash: string): string {
  return decode(hash.replace(/^#\/?/, '').split(/[?#]/)[0]);
}

/** @deprecated screens now live in the path: use pathForTab. Kept so old imports keep compiling; returns the path form. */
export const hashForTab = pathForTab;

/**
 * Screen id of the current location. A legacy #/<screen> URL opened on the root path is rewritten once to
 * /<screen> with replaceState (the query string is kept, so a pending Keycloak ?code=...&state=... survives).
 */
export function readTabFromLocation(loc: Location = window.location, history: History = window.history): string {
  const fromPath = tabFromPath(loc.pathname);
  if (fromPath || isReservedPath(loc.pathname) || !/^#\//.test(loc.hash)) return fromPath;
  const legacy = tabFromHash(loc.hash);
  if (!legacy || isReservedPath(`/${legacy}`)) return '';
  history.replaceState(null, '', pathForTab(legacy) + loc.search);
  return legacy;
}

export function tabLabel(tab: string, language: string): string {
  const def = TAB_BY_ID[canonicalTab(tab)];
  if (!def) return tab;
  return language === 'fr' ? def.fr : def.en;
}

export function documentTitle(label: string): string {
  return label ? `${label} · ${BRAND}` : BRAND;
}

/** Screen state backed by the URL path (History API). navigate() pushes a history entry; replace() does not. */
export function usePathTab(): { tab: string; navigate: (tab: string) => void; replace: (tab: string) => void } {
  const [tab, setTab] = useState<string>(() => (typeof window === 'undefined' ? '' : readTabFromLocation()));
  useEffect(() => {
    const onChange = () => setTab(readTabFromLocation());
    // hashchange only matters for a legacy #/<screen> link followed while the app is open.
    window.addEventListener('hashchange', onChange);
    window.addEventListener('popstate', onChange);
    return () => {
      window.removeEventListener('hashchange', onChange);
      window.removeEventListener('popstate', onChange);
    };
  }, []);
  const navigate = useCallback((next: string) => {
    if (tabFromPath(window.location.pathname) === next) return;
    window.history.pushState(null, '', pathForTab(next));
    setTab(next);
  }, []);
  const replace = useCallback((next: string) => {
    window.history.replaceState(null, '', pathForTab(next));
    setTab(next);
  }, []);
  return { tab, navigate, replace };
}

/** @deprecated old name of usePathTab. */
export const useHashTab = usePathTab;
