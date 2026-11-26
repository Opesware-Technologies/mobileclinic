/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * withRoleGuard — Higher-Order Component and utility ensuring unauthorized navigation attempts
 * automatically redirect the user to their permitted landing tab with a clear toast alert.
 */
import React, { useEffect, useRef } from 'react';
import type { AppRole, Language } from '../types/index';
import { canSeeTab, getActiveFacilityType } from './permissions';
import { primaryRole } from './roles';
import { landingTab } from './menus';
import { offlineDb } from '../db/offlineSqlEngine';
import { ShieldAlert } from 'lucide-react';

export interface RoleGuardProps {
  roles: AppRole[];
  currentTab: string;
  requiredTab: string;
  onRedirect: (landingTab: string, alertMessage: string) => void;
  language?: Language;
  children: React.ReactNode;
}

export function getDefaultLandingTab(roles: AppRole[]): string {
  return landingTab(primaryRole(roles), getActiveFacilityType());
}

export const RoleGuard: React.FC<RoleGuardProps> = ({
  roles,
  currentTab,
  requiredTab,
  onRedirect,
  language = 'en',
  children,
}) => {
  const fr = language === 'fr';
  const permitted = canSeeTab(roles, requiredTab, getActiveFacilityType());
  const loggedRef = useRef<string | null>(null);

  useEffect(() => {
    if (!permitted) {
      const landing = getDefaultLandingTab(roles);
      const dedupeKey = `${roles.join(',')}:${requiredTab}:${currentTab}`;
      if (loggedRef.current !== dedupeKey) {
        loggedRef.current = dedupeKey;
        try {
          const actorRole = primaryRole(roles);
          offlineDb.logActivity(
            'UPDATE_RBAC',
            `Unauthorized access attempt to module '${requiredTab}' blocked by RoleGuard; redirected to '${landing}'.`,
            requiredTab,
            'failure',
            { id: `role-${actorRole}`, fullName: actorRole, role: actorRole },
          );
        } catch {
          // ignore if offline store is not ready
        }
      }
      const msg = fr
        ? `Accès non autorisé au module ${requiredTab}. Redirection vers votre tableau de bord.`
        : `Unauthorized access attempt to module '${requiredTab}'. Redirecting to permitted landing tab.`;
      onRedirect(landing, msg);
    }
  }, [permitted, roles, requiredTab, currentTab, onRedirect, fr]);

  if (!permitted) {
    return (
      <div className="rounded-2xl border border-amber-200 bg-amber-50 p-6 text-center space-y-3 max-w-lg mx-auto my-12">
        <ShieldAlert className="w-10 h-10 text-amber-600 mx-auto" />
        <h3 className="text-base font-semibold text-amber-900">
          {fr ? 'Redirection de sécurité RBAC active' : 'RBAC Security Guard Active'}
        </h3>
        <p className="text-xs text-amber-700">
          {fr
            ? 'Vous ne disposez pas des privilèges requis pour consulter cet écran. Redirection...'
            : 'You do not hold the required permissions to view this screen. Redirecting to your permitted landing tab...'}
        </p>
      </div>
    );
  }

  return <>{children}</>;
};

/**
 * Higher-Order Component wrapping any screen component with RBAC role guarding.
 */
export function withRoleGuard<P extends object>(
  WrappedComponent: React.ComponentType<P>,
  requiredTab: string
) {
  return function GuardedComponent(props: P & { roles: AppRole[]; currentTab: string; onRedirect: (tab: string, msg: string) => void; language?: Language }) {
    const { roles, currentTab, onRedirect, language, ...rest } = props;
    return (
      <RoleGuard roles={roles} currentTab={currentTab} requiredTab={requiredTab} onRedirect={onRedirect} language={language}>
        <WrappedComponent {...(rest as P)} />
      </RoleGuard>
    );
  };
}
