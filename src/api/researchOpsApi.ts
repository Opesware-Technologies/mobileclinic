/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Research / CTMS operations (api.research_ctms): pharmacy FHIR dispensation ingest, study-salt rotation and data-licensing
 * agreements (sign, ledger, cash payout instruction, in-kind claim). A payout records an instruction only: no payment is executed.
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type PharmacyIngestRequest = S['PharmacyIngestRequest'];
export type PharmacyIngestResult = S['PharmacyIngestResult'];
export type StudySaltRotation = S['StudySaltRotation'];
export type LicensingAgreement = S['LicensingAgreement'];
export type LicensingAgreementPage = S['LicensingAgreementPage'];
export type LicensingAgreementRequest = S['LicensingAgreementRequest'];
export type LicensingSignRequest = S['LicensingSignRequest'];
export type CashPayoutRequest = S['CashPayoutRequest'];
export type InKindClaimRequest = S['InKindClaimRequest'];
export type LicensingLedgerEntry = S['LicensingLedgerEntry'];
export type LicensingLedgerPage = S['LicensingLedgerPage'];

export function createResearchOpsApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/research-ctms');
  return {
    ingestPharmacy: (input: PharmacyIngestRequest, key?: string) => m.create<PharmacyIngestResult>('/pharmacy-dispensations/ingest', input, key),
    /** Admin only. Starts a NEW salt version; new pseudonyms cannot be linked to earlier versions. */
    rotateStudySalt: (protocolId: string) => m.post<StudySaltRotation>(`/study-salts/${enc(protocolId)}/rotation`),
    listAgreements: (o: ListOptions = {}) => m.get<LicensingAgreementPage>('/licensing-agreements', o),
    createAgreement: (input: LicensingAgreementRequest, key?: string) => m.create<LicensingAgreement>('/licensing-agreements', input, key),
    signAgreement: (facilityId: string, input: LicensingSignRequest) => m.post<LicensingAgreement>(`/licensing-agreements/${enc(facilityId)}/signature`, input),
    getLedger: (facilityId: string, o: ListOptions = {}) => m.get<LicensingLedgerPage>(`/licensing-agreements/${enc(facilityId)}/ledger`, o),
    requestCashPayout: (facilityId: string, input: CashPayoutRequest, key?: string) => m.create<LicensingLedgerEntry>(`/licensing-agreements/${enc(facilityId)}/cash-payouts`, input, key),
    claimInKind: (facilityId: string, input: InKindClaimRequest, key?: string) => m.create<LicensingLedgerEntry>(`/licensing-agreements/${enc(facilityId)}/in-kind-claims`, input, key),
  };
}
