/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed clients for the paperless clinic workflow (D730-D749): hospital_operations desk queues and actions, revenue_cycle catalogue
 * and tariff prices. Used only by DeskQueue and CatalogueManager when the tenant flags api.hospital_operations / api.revenue_cycle are ON.
 * The client never computes a price or a stock figure: it shows what the server returned.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type WorkItem = S['WorkItem'];
export type WorkItemPage = S['WorkItemPage'];
export type DispenseResult = S['DispenseResult'];
export type AdministrationRequest = S['AdministrationRequest'];
export type Administration = S['Administration'];
export type AdmissionRequestRequest = S['AdmissionRequestRequest'];
export type CatalogueItem = S['CatalogueItem'];
export type CatalogueItemPage = S['CatalogueItemPage'];
export type CatalogueItemRequest = S['CatalogueItemRequest'];
export type CatalogueItemUpdateRequest = S['CatalogueItemUpdateRequest'];
export type CatalogueImportRow = S['CatalogueImportRow'];
export type CatalogueImportResult = S['CatalogueImportResult'];
export type TariffPrice = S['TariffPrice'];
export type TariffPricePage = S['TariffPricePage'];
export type TariffChange = S['TariffChange'];
export type TariffChangePage = S['TariffChangePage'];
export type TariffPriceRequest = S['TariffPriceRequest'];
export type TariffPriceUpdateRequest = S['TariffPriceUpdateRequest'];
export type InvoicePage = S['InvoicePage'];
export type Invoice = S['Invoice'];

export type Desk = WorkItem['queue'];
export const DESKS: readonly Desk[] = ['triage', 'doctor', 'pharmacy', 'lab', 'imaging', 'admission', 'cashier'];
export type CatalogueKind = CatalogueItem['kind'];
export const CATALOGUE_KINDS: readonly CatalogueKind[] = ['medication', 'lab_test', 'imaging', 'service', 'bed'];
export type TariffCategory = TariffPrice['category'];
export const TARIFF_CATEGORIES: readonly TariffCategory[] = ['consultation', 'laboratory', 'pharmacy', 'inpatient_bed', 'procedure'];

export function createWorkflowApi(client: Client) {
  const ops = moduleCalls(client, '/api/v1/hospital-operations');
  const rev = moduleCalls(client, '/api/v1/revenue-cycle');
  return {
    listQueue: (desk: Desk, o: ListOptions & { status?: string; patientId?: string } = {}) => ops.get<WorkItemPage>(`/queues/${enc(desk)}`, o),
    completeItem: (id: string) => ops.post<WorkItem>(`/worklist-items/${enc(id)}/complete`),
    /** Not retried blindly: the server is idempotent per item (a done item changes nothing), so pressing again is safe. */
    dispense: (id: string) => ops.post<DispenseResult>(`/worklist-items/${enc(id)}/dispense`),
    checkIn: (patientId: string, key?: string) => ops.create<WorkItem>('/check-ins', { patientId }, key),
    requestAdmission: (input: AdmissionRequestRequest, key?: string) => ops.create<WorkItem>('/admission-requests', input, key),
    recordAdministration: (input: AdministrationRequest, key?: string) => ops.create<Administration>('/administrations', input, key),
    /** Cashier view: the open invoice(s) of a patient, read from revenue_cycle (needs api.revenue_cycle ON as well). */
    listPatientInvoices: (patientId: string) => rev.get<InvoicePage>('/invoices', { patientId, limit: 50 }),

    listCatalogue: (o: ListOptions & { kind?: CatalogueKind; active?: boolean } = {}) => rev.get<CatalogueItemPage>('/catalogue-items', o),
    createCatalogueItem: (input: CatalogueItemRequest, key?: string) => rev.create<CatalogueItem>('/catalogue-items', input, key),
    updateCatalogueItem: (id: string, input: CatalogueItemUpdateRequest) => rev.put<CatalogueItem>(`/catalogue-items/${enc(id)}`, input),
    /** All or nothing, upsert by (kind, code). The server has NO dry-run mode: previews are computed in the browser. */
    importCatalogue: (items: CatalogueImportRow[]) => rev.post<CatalogueImportResult>('/catalogue-items/import', { items }),
    listTariffs: (o: ListOptions & { category?: TariffCategory } = {}) => rev.get<TariffPricePage>('/tariff-prices', o),
    createTariff: (input: TariffPriceRequest, key?: string) => rev.create<TariffChange>('/tariff-prices', input, key),
    updateTariff: (id: string, input: TariffPriceUpdateRequest) => rev.put<TariffChange>(`/tariff-prices/${enc(id)}`, input),
    /** D1080: tariff writes are proposals; a DIFFERENT admin approves or rejects them. */
    retireTariff: (id: string, reason: string) => rev.post<TariffChange>(`/tariff-prices/${enc(id)}/retire`, { reason }),
    listTariffChanges: (o: ListOptions & { status?: TariffChange['status'] } = {}) => rev.get<TariffChangePage>('/tariff-changes', o),
    approveTariffChange: (id: string, note?: string) => rev.post<TariffChange>(`/tariff-changes/${enc(id)}/approve`, { note }),
    rejectTariffChange: (id: string, note: string) => rev.post<TariffChange>(`/tariff-changes/${enc(id)}/reject`, { note }),
  };
}
export type WorkflowApi = ReturnType<typeof createWorkflowApi>;
