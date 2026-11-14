/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Visible 401 / 403 of the identity bridge (only mounted when VITE_OPES_IDENTITY_BRIDGE is firebase or exchange).
 * 401: the server did not accept the session even after one token refresh -> sign in again.
 * 403: signed in, but the server has no active membership for this account (not registered, suspended, clinic closed).
 * The banner states the fact and never hides data silently; the offline/legacy path of every screen is unchanged.
 */
import React, { useSyncExternalStore } from 'react';
import { clearAuthNotice, getAuthNotice, subscribeAuthNotice } from '../api/identityBridge';

export function IdentityBridgeNotice({ onSignOut }: { onSignOut?: () => void }) {
  const notice = useSyncExternalStore(subscribeAuthNotice, getAuthNotice, getAuthNotice);
  if (!notice) return null;
  const forbidden = notice.kind === 'forbidden';
  return (
    <div
      role="alert"
      data-testid="identity-bridge-notice"
      data-kind={notice.kind}
      className="fixed top-0 inset-x-0 z-[100] bg-red-700 text-white text-sm px-4 py-2 flex items-center justify-between gap-3 shadow"
    >
      <span>
        {forbidden
          ? 'The server refused this account (HTTP 403): it is not registered for this clinic, or it has been suspended. Server data is not available. Contact your clinic administrator.'
          : 'The server did not accept your session (HTTP 401). Sign in again to reach server data.'}
      </span>
      <span className="flex gap-2 shrink-0">
        {onSignOut && (
          <button type="button" className="underline font-semibold" onClick={() => { clearAuthNotice(); onSignOut(); }}>
            Sign out
          </button>
        )}
        <button type="button" className="underline" onClick={() => clearAuthNotice()} aria-label="Dismiss">
          Dismiss
        </button>
      </span>
    </div>
  );
}
