/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the platform master catalogue (drugs, lab tests, imaging, services).
 *  - Tenant side lives under /api/v1/revenue-cycle (flag api.revenue_cycle): typeahead search, bulk match, the facility's proposals,
 *    and the catalogue-item master links (from-master, link/unlink, propose, auto-link, reconcile-import).
 *  - Platform-owner side lives under /api/v1/platform/control-plane/master-catalogue (flag api.platform_admin).
 * Types are hand-written to match the contract; they stay compatible with the generated CatalogueItem.
 */
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';
import type { CatalogueItem, CatalogueKind } from './workflowApi';

export type MasterItemType = 'drug' | 'lab_test' | 'imaging' | 'service';
export const MASTER_ITEM_TYPES: readonly MasterItemType[] = ['drug', 'lab_test', 'imaging', 'service'];
export type MasterItemStatus = 'active' | 'deprecated' | 'merged';
export type MasterLinkStatus = 'linked' | 'unmatched' | 'pending_review';

export interface MasterItemFields {
  name: string;
  strength?: string | null; form?: string | null; route?: string | null; atcCode?: string | null;
  loincCode?: string | null; specimen?: string | null; unit?: string | null; referenceRange?: string | null;
  modality?: string | null; bodyPart?: string | null; category?: string | null;
}
export interface MasterItem extends MasterItemFields {
  id: string; type: MasterItemType; synonyms: string[]; status: MasterItemStatus; mergedInto?: string | null; version: number; updatedAt: string;
}
export interface MasterItemRequest extends MasterItemFields { type: MasterItemType; synonyms?: string[] }
export interface MasterItemUpdate extends Partial<MasterItemFields> { version: number; synonyms?: string[]; status?: 'active' | 'deprecated' }
export interface MasterCandidate { item: MasterItem; score: number; matchedOn: 'exact' | 'synonym' | 'fuzzy'; matchedText: string }
export type MatchAction = 'link' | 'review' | 'new';
export interface MatchResult { row: number; type: MasterItemType; name: string; normalized: string; action: MatchAction; candidates: MasterCandidate[] }

export type ProposalStatus = 'pending' | 'accepted' | 'merged' | 'rejected';
export interface Proposal {
  id: string; tenantId: string; catalogueItemId: string | null; type: MasterItemType; proposedName: string; detail: string | null;
  status: ProposalStatus; masterItemId: string | null; createdAt: string; createdBy: string; decidedBy: string | null; decidedAt: string | null; note: string | null;
}
export interface CursorPage<T> { items: T[]; nextCursor: string | null }

/** The facility catalogue item with its master link (fields optional so older servers still type-check). */
export type LinkedCatalogueItem = CatalogueItem & { masterItemId?: string | null; masterStatus?: MasterLinkStatus; masterName?: string | null };

export interface AutoLinkResult { dryRun: boolean; linked: number; proposed: number; review: number; unchanged: number }
export type ImportRowAction = 'link' | 'review' | 'new' | 'skip';
export interface ImportDecision { row: number; action: 'link' | 'new' | 'skip'; masterItemId?: string }
export interface ReconcileRequest { fileName: string; csv?: string; xlsxBase64?: string; dryRun: boolean; decisions?: ImportDecision[] }
export interface ReconcileRow {
  row: number; kind: string; code: string; name: string; tariffCode: string | null; action: ImportRowAction; masterItemId: string | null;
  candidates: MasterCandidate[]; existingItemId: string | null; status: 'create' | 'link_existing' | 'unchanged' | 'duplicate' | 'rejected'; reason: string | null;
}
export interface ReconcileResult { dryRun: boolean; rows: ReconcileRow[]; created: number; linked: number; proposed: number; skipped: number; rejected: number }

export interface MasterHistoryEntry { version: number; action: string; actor: string; at: string; snapshot: unknown }
export interface MasterImportResult { dryRun: boolean; created: number; synonymsAdded: number; duplicates: number; rejected: number; rejects: { row: number; reason: string }[] }
export interface ProposalDecision { action: 'accept' | 'merge' | 'reject'; masterItemId?: string; item?: MasterItemRequest; note?: string }

/** Tenant catalogue kind <-> master type ('bed' has no master type). */
export function masterTypeForKind(kind: CatalogueKind | string): MasterItemType | null {
  if (kind === 'medication' || kind === 'drug') return 'drug';
  return kind === 'lab_test' || kind === 'imaging' || kind === 'service' ? kind : null;
}
export function kindForMasterType(type: MasterItemType): CatalogueKind { return (type === 'drug' ? 'medication' : type) as CatalogueKind; }

/** One-line description of a master item: name plus the attributes that tell two similar items apart. */
export function masterItemDetail(i: MasterItem): string {
  const parts = i.type === 'drug' ? [i.strength, i.form, i.route]
    : i.type === 'lab_test' ? [i.specimen, i.unit, i.loincCode]
    : i.type === 'imaging' ? [i.modality, i.bodyPart] : [i.category];
  return parts.filter((p): p is string => !!p && !!p.trim()).join(' · ');
}

export function createMasterCatalogueApi(client: Client) {
  const rev = moduleCalls(client, '/api/v1/revenue-cycle');
  return {
    search: (o: { type: MasterItemType; q: string; limit?: number; cursor?: string }, signal?: AbortSignal) => {
      void signal; // the shared client has no abort support; callers ignore late answers instead
      return rev.get<CursorPage<MasterCandidate>>('/master-catalogue/search', o);
    },
    match: (rows: { type: MasterItemType; name: string }[]) => rev.post<{ results: MatchResult[] }>('/master-catalogue/match', { rows }),
    listProposals: (o: ListOptions & { status?: ProposalStatus } = {}) => rev.get<CursorPage<Proposal>>('/master-catalogue/proposals', o),
    addFromMaster: (input: { masterItemId: string; code?: string; tariffCode?: string }, key?: string) =>
      rev.create<LinkedCatalogueItem>('/catalogue-items/from-master', input, key),
    link: (itemId: string, masterItemId: string) => rev.put<LinkedCatalogueItem>(`/catalogue-items/${enc(itemId)}/master-link`, { masterItemId }),
    unlink: (itemId: string) => client.call<LinkedCatalogueItem>('DELETE', `/api/v1/revenue-cycle/catalogue-items/${enc(itemId)}/master-link`),
    propose: (itemId: string, note?: string) => rev.post<Proposal>(`/catalogue-items/${enc(itemId)}/master-proposal`, { note }),
    autoLink: (dryRun: boolean) => rev.post<AutoLinkResult>('/catalogue-items/master-links/auto', { dryRun }),
    reconcileImport: (req: ReconcileRequest) => rev.post<ReconcileResult>('/catalogue-items/reconcile-import', req),
  };
}
export type MasterCatalogueApi = ReturnType<typeof createMasterCatalogueApi>;

export function createMasterCatalogueAdminApi(client: Client) {
  const base = '/api/v1/platform/control-plane/master-catalogue';
  const m = moduleCalls(client, base);
  return {
    listItems: (o: ListOptions & { type?: MasterItemType; status?: MasterItemStatus; q?: string } = {}) => m.get<CursorPage<MasterItem>>('/items', o),
    createItem: (input: MasterItemRequest, key?: string) => m.create<MasterItem>('/items', input, key),
    updateItem: (id: string, input: MasterItemUpdate) => m.put<MasterItem>(`/items/${enc(id)}`, input),
    mergeItem: (id: string, intoId: string) => m.post<MasterItem>(`/items/${enc(id)}/merge`, { intoId }),
    history: (id: string, o: ListOptions = {}) => m.get<CursorPage<MasterHistoryEntry>>(`/items/${enc(id)}/history`, o),
    importItems: (input: { csv?: string; xlsxBase64?: string; dryRun: boolean }) => m.post<MasterImportResult>('/import', input),
    listProposals: (o: ListOptions & { status?: ProposalStatus } = {}) => m.get<CursorPage<Proposal>>('/proposals', o),
    decide: (id: string, d: ProposalDecision) => m.post<Proposal>(`/proposals/${enc(id)}/decision`, d),
  };
}
export type MasterCatalogueAdminApi = ReturnType<typeof createMasterCatalogueAdminApi>;

/** Reads a chosen file for reconcile-import: .xlsx/.xls as base64 (first sheet is read by the server), anything else as text. */
export async function readImportFile(file: File): Promise<Pick<ReconcileRequest, 'fileName' | 'csv' | 'xlsxBase64'>> {
  const isXlsx = /\.xlsx?$/i.test(file.name);
  if (!isXlsx) return { fileName: file.name, csv: await file.text() };
  const buf = new Uint8Array(await file.arrayBuffer());
  let bin = '';
  for (let i = 0; i < buf.length; i += 0x8000) bin += String.fromCharCode(...buf.subarray(i, i + 0x8000));
  return { fileName: file.name, xlsxBase64: btoa(bin) };
}
export const MAX_IMPORT_BYTES = 2 * 1024 * 1024;
