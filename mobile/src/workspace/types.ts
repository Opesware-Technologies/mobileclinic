/** Server workspace (GET /api/v1/platform/workspace?facilityId=): what to SHOW at a facility for the caller's roles. Hides only; the server still enforces RBAC. */
export type FacilityType = 'hospital' | 'health_centre' | 'clinic' | 'pharmacy' | 'laboratory' | 'imaging_centre' | 'diagnostic_centre';
export interface WorkspaceEntry { id: string; route?: string | null }
export interface Workspace {
  facilityId: string;
  facilityType: FacilityType;
  services: string[];
  commonServices: string[];
  roles: string[];
  modules: string[];
  web: { screens: string[]; landing?: string | null };
  mobile: { tabs: string[]; screens: string[]; queues: string[] };
  home: WorkspaceEntry[];
  quickActions: WorkspaceEntry[];
  catalogueVersion: number;
}
