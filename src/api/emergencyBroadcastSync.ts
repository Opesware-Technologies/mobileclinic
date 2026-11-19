/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Binds emergencyBroadcastService to the server (api.hospital_operations ON). The server's checklist ids (chk-0..n) and code
 * vocabulary match the TypeScript ones, so the server view maps straight onto EmergencyBroadcast.
 */
import { useEffect } from 'react';
import type { EmergencyBroadcast } from '../types/index.ts';
import { createHospitalOperationsApi, type ServerEmergencyBroadcast } from './hospitalOperationsApi';
import { useModuleApi } from './moduleSource';
import { getActiveFacility } from './activeFacility';
import { emergencyBroadcastService, type EmergencyServerSync } from '../services/emergencyBroadcastService.ts';

type Api = ReturnType<typeof createHospitalOperationsApi>;

export function fromServer(s: ServerEmergencyBroadcast): Partial<EmergencyBroadcast> & { id: string } {
  const v = s as unknown as Record<string, unknown>;
  const out: Partial<EmergencyBroadcast> & { id: string } = { id: String(v.id) };
  if (typeof v.status === 'string') out.status = v.status as EmergencyBroadcast['status'];
  if (Array.isArray(v.acknowledgedBy)) out.acknowledgedBy = v.acknowledgedBy as EmergencyBroadcast['acknowledgedBy'];
  if (Array.isArray(v.checklist)) {
    out.checklist = (v.checklist as Array<Record<string, unknown>>).map((c) => ({
      id: String(c.id), label: String(c.label), checked: c.checked === true,
      checkedBy: (c.checkedBy as string | null) ?? undefined, checkedAt: (c.checkedAt as string | null) ?? undefined,
    }));
  }
  if (typeof v.resolvedAt === 'string') out.resolvedAt = v.resolvedAt;
  if (typeof v.resolvedBy === 'string') out.resolvedBy = v.resolvedBy;
  return out;
}

export function createEmergencyServerSync(api: Api, facility: () => string | null = getActiveFacility): EmergencyServerSync {
  return {
    trigger: async (b) => {
      const facilityId = facility();
      if (!facilityId) throw new Error('no active facility; broadcast kept local');
      return fromServer(await api.triggerEmergencyBroadcast({
        facilityId, codeType: b.codeType, title: b.title, location: b.location, wardId: b.wardId, patientId: b.patientId,
        patientName: b.patientName, initiatorName: b.initiatorName, initiatorRole: b.initiatorRole, notes: b.notes,
      }));
    },
    acknowledge: async (id, name, role) => fromServer(await api.acknowledgeEmergencyBroadcast(id, { responderName: name, role })),
    toggle: async (id, item, name) => fromServer(await api.toggleEmergencyChecklistItem(id, item, { responderName: name })),
    standDown: async (id, name) => fromServer(await api.standDownEmergencyBroadcast(id, { resolverName: name })),
  };
}

/** Mount once (EmergencyBroadcastBanner): flag ON -> server-authoritative mirror; OFF -> local-only (unchanged offline behaviour). */
export function useEmergencyBroadcastServerSync(): void {
  const api = useModuleApi('hospital_operations', createHospitalOperationsApi);
  useEffect(() => {
    emergencyBroadcastService.setServerSync(api ? createEmergencyServerSync(api) : null);
    return () => emergencyBroadcastService.setServerSync(null);
  }, [api]);
}
