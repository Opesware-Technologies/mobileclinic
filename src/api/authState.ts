/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Global API auth state (D262): the typed client reports every 401/403 here so the app can show ONE clear state
 * ("signed out" for 401, "access refused" for 403) instead of each screen guessing. Only API calls report, so with every
 * flag OFF / no runtime nothing changes. Holds no token or response body: method, path, status and time only.
 */
export type AuthProblem = { status: 401 | 403; method: string; path: string; at: number };

let current: AuthProblem | null = null;
const listeners = new Set<() => void>();

export function reportAuthProblem(status: number, method: string, path: string): void {
  if (status !== 401 && status !== 403) return;
  // A 401 (session gone) is never downgraded by a later 403.
  if (current?.status === 401 && status === 403) return;
  current = { status, method, path: path.split('?')[0], at: Date.now() };
  listeners.forEach((l) => l());
}

export function getAuthProblem(): AuthProblem | null { return current; }

export function clearAuthProblem(): void {
  if (!current) return;
  current = null;
  listeners.forEach((l) => l());
}

export function subscribeAuthProblem(fn: () => void): () => void {
  listeners.add(fn);
  return () => { listeners.delete(fn); };
}
