/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server calls behind every printed document: issue (create on the server: verification code + SHA-256 digest), void, letterhead, and the public
 * verification lookup (no login, no patient data).
 */
import { getApiRuntime, apiBaseUrlFromEnv } from '../../api/apiRuntime';
import { moduleCalls, enc, newIdempotencyKey } from '../../api/apiCommon';
import type { DocumentType } from './documentTypes';

export interface IssuedDocument {
  id: string;
  facilityId?: string | null;
  templateType: DocumentType;
  title: string;
  patientId?: string | null;
  patientName?: string | null;
  facilityName: string;
  clinicianName: string;
  issuedDate: string;
  contentData: Record<string, unknown>;
  verificationCode: string;
  verificationUrl?: string;
  contentSha256?: string | null;
  createdAt: string;
  voidedAt?: string | null;
  voidReason?: string | null;
  version: number;
}

export interface IssueRequest {
  templateType: DocumentType;
  title: string;
  patientId?: string | null;
  facilityId?: string | null;
  nationalHealthId?: string | null;
  facilityName: string;
  clinicianName: string;
  minSanteId?: string | null;
  issuedDate: string;
  contentData: Record<string, unknown>;
}

export interface Letterhead {
  facilityId?: string;
  organisationName?: string | null;
  facilityName?: string | null;
  address?: string | null;
  phone?: string | null;
  email?: string | null;
  taxId?: string | null;
  registrationId?: string | null;
  logoDataUrl?: string | null;
  watermarkText?: string | null;
}

export interface PublicVerification {
  status: 'valid' | 'void' | 'unknown';
  documentType?: string | null;
  issueDate?: string | null;
  issuingFacility?: string | null;
  organisation?: string | null;
  digestMatch?: boolean | null;
}

function governance() {
  const rt = getApiRuntime();
  if (!rt) throw new Error('The server is not connected: documents can only be issued online.');
  return moduleCalls(rt.client, '/api/v1/governance');
}

export const documentsApi = {
  /** True when documents can be issued on the server (runtime configured and api.governance ON). */
  async available(): Promise<boolean> {
    const rt = getApiRuntime();
    return rt ? rt.flags.isEnabled('governance') : false;
  },
  issue: (input: IssueRequest, key: string = newIdempotencyKey()) => governance().create<IssuedDocument>('/generated-documents', input, key),
  get: (id: string) => governance().get<IssuedDocument>(`/generated-documents/${enc(id)}`),
  void: (id: string, reason: string, expectedVersion: number) =>
    governance().post<IssuedDocument>(`/generated-documents/${enc(id)}/void`, { reason, expectedVersion }),
  letterhead: (facilityId?: string) => governance().get<Letterhead>('/document-branding', facilityId ? { facilityId } : {}),
};

/** Public lookup; works without a session. */
export async function verifyDocumentCode(code: string, fetchImpl: typeof fetch = fetch, baseUrl = apiBaseUrlFromEnv() ?? ''): Promise<PublicVerification> {
  const res = await fetchImpl(`${baseUrl}/api/v1/public/documents/verify/${encodeURIComponent(code)}`, { headers: { Accept: 'application/json' } });
  if (res.status === 429) throw new Error('Too many verification requests. Please wait a minute and try again.');
  if (!res.ok) throw new Error(`Verification service unavailable (${res.status}).`);
  return (await res.json()) as PublicVerification;
}

export interface DischargeSummary {
  admissionId: string; diagnosis: string; course: string; medicationReconciliation: string; procedures: string; condition: string;
  followUp: string; referrals: string; alerts: string; signedBy: string; signedAt: string;
}

/** The signed structured discharge summary of an admission (GET /api/v1/inpatient-acute/admissions/{id}/discharge-summary). */
export function fetchDischargeSummary(admissionId: string): Promise<DischargeSummary> {
  const rt = getApiRuntime();
  if (!rt) return Promise.reject(new Error('The server is not connected.'));
  return moduleCalls(rt.client, '/api/v1/inpatient-acute').get<DischargeSummary>(`/admissions/${enc(admissionId)}/discharge-summary`);
}
