/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the public website submissions (contact, proposals, custom-build scoping, facility sign-up requests) as the platform
 * operators see them: /api/v1/platform/website-inquiries (saas_admin / platform_admin). Every submission is stored on the server first and
 * e-mailed to the sales inbox; notifyStatus says whether that e-mail went out.
 */
import { type Client, enc, moduleCalls } from './apiCommon';

export type WebsiteInquiryKind = 'general_contact' | 'cloud_saas' | 'on_premise_perpetual' | 'custom_enterprise' | 'signup_request';
export type WebsiteInquiryStatus = 'NEW' | 'HANDLED';

export interface WebsiteInquiry {
  id: string;
  referenceCode: string;
  kind: WebsiteInquiryKind;
  fullName: string;
  email: string;
  organization: string;
  facilityType?: string | null;
  message?: string | null;
  details: Record<string, string | number | boolean>;
  status: WebsiteInquiryStatus;
  createdAt: string;
  handledBy?: string | null;
  handledAt?: string | null;
  notifyStatus: 'PENDING' | 'SENT' | 'FAILED' | 'SKIPPED';
  notifyAttempts: number;
  version: number;
}

export interface WebsiteInquiryPage { items: WebsiteInquiry[]; nextCursor?: string | null }

export function createWebsiteInquiriesApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/website-inquiries');
  return {
    list: (q: { status?: WebsiteInquiryStatus; kind?: WebsiteInquiryKind; cursor?: string; limit?: number } = {}) => m.get<WebsiteInquiryPage>('', q),
    markHandled: (id: string) => m.post<WebsiteInquiry>(`/${enc(id)}/handled`),
  };
}

export type WebsiteInquiriesApi = ReturnType<typeof createWebsiteInquiriesApi>;
