/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Identified-PHI export mode relies on the identity provider's MFA (owner decision 2026-11-18, docs/DECISIONS_LOG.md). The Node
 * POST /api/auth/step-up route accepted any 4-8 digit code and is removed; the SPA never calls it. With a Java runtime the server
 * says whether this sign-in used a second factor (GET /api/v1/platform/identity/me -> mfaVerified, from the Keycloak `amr` claim
 * otp/mfa); without MFA the user is asked to sign in again with two-factor. Fail closed: an unreadable answer is "MFA required".
 * With no Java runtime (offline build, flags OFF) the local offline behaviour is unchanged and nothing is sent anywhere.
 */
import { ApiProblem } from './opesClient';

export type IdentifiedMfaGate = 'allowed' | 'mfa_required' | 'offline';

export interface IdentitySource {
  me: () => Promise<{ mfaVerified?: boolean | null }>;
}

export async function checkIdentifiedExportMfa(identity: IdentitySource | null): Promise<IdentifiedMfaGate> {
  if (!identity) return 'offline';
  try {
    const me = await identity.me();
    return me?.mfaVerified === true ? 'allowed' : 'mfa_required';
  } catch {
    return 'mfa_required';
  }
}

/** A server refusal because the sign-in has no second factor (403 naming MFA / step-up). */
export function isMfaRefusal(e: unknown): boolean {
  if (!(e instanceof ApiProblem) || e.status !== 403) return false;
  const p = e.problem as { title?: string; detail?: string; code?: string };
  const text = `${p.code ?? ''} ${p.title ?? ''} ${p.detail ?? ''}`.toLowerCase();
  return /mfa|step[-_ ]?up|two-factor|multi-factor/.test(text);
}

export function mfaSignInAgainMessage(language: string | undefined): string {
  return language === 'fr'
    ? "Reconnectez-vous avec l'authentification à deux facteurs pour utiliser le mode identifié."
    : 'Sign in again with two-factor authentication to use identified mode.';
}

export function pickFacilityMessage(language: string | undefined): { title: string; body: string; label: string; go: string; cancel: string } {
  return language === 'fr'
    ? {
        title: 'Choisissez un établissement',
        body: "Le serveur traite un établissement à la fois. Choisissez l'établissement à utiliser pour cette opération.",
        label: 'Établissement',
        go: 'Continuer',
        cancel: 'Annuler',
      }
    : {
        title: 'Pick one facility',
        body: 'The server works on one facility at a time. Choose the facility to use for this operation.',
        label: 'Facility',
        go: 'Continue',
        cancel: 'Cancel',
      };
}
