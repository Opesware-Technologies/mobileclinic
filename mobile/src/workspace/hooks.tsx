/** Fetches the facility workspace on sign-in and whenever the facility switcher changes. 404 (older server) or any error => null => role-only behaviour. */
import { useQuery } from '@tanstack/react-query';
import { useApp } from '../AppProvider';
import { ApiProblem } from '../api/problem';
import { experienceFor, type AppRole } from '../auth/roles';
import { useFacilityNames } from '../shell/hooks';
import { workspaceFacility } from './logic';
import type { Workspace } from './types';

export const workspacePath = '/api/v1/platform/workspace';

export async function fetchWorkspace(get: (path: string, q?: Record<string, string | undefined>) => Promise<Workspace>, facilityId: string): Promise<Workspace | null> {
  try {
    return await get(workspacePath, { facilityId });
  } catch (e) {
    if (e instanceof ApiProblem && (e.status === 404 || e.status === 403)) return null;   // endpoint missing on this server, or no staff workspace
    throw e;
  }
}

export function useWorkspace(): { ws: Workspace | null; roles: AppRole[]; loading: boolean } {
  const { api, user, facilityId } = useApp();
  const names = useFacilityNames();
  const roles = user?.roles ?? [];
  const fac = workspaceFacility(facilityId, user?.facilityIds ?? [], names.data);
  const staff = !!user && experienceFor(roles) === 'practitioner';
  const q = useQuery({
    queryKey: ['workspace', user?.subject ?? null, fac, roles.join(',')],
    queryFn: () => fetchWorkspace((p, x) => api.get<Workspace>(p, x), fac!),
    enabled: staff && !!fac, retry: false, staleTime: 5 * 60_000, gcTime: 24 * 60 * 60_000,
  });
  return { ws: q.data ?? null, roles, loading: q.isLoading };
}
