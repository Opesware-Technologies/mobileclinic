/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the e-mail log: every e-mail the application sent (sales-inbox notice, submitter acknowledgement, welcome e-mails), as the platform
 * operators see it: /api/v1/platform/email-log (saas_admin / platform_admin). Read only. The detail carries the exact HTML that was sent: render it
 * ONLY in a sandboxed iframe (docs/EMAILS.md).
 */
import { type Client, enc, moduleCalls } from './apiCommon';

export type EmailKind = 'inquiry_notice' | 'inquiry_ack' | 'welcome_tenant_admin' | 'welcome_staff';
export type EmailStatus = 'QUEUED' | 'SENT' | 'FAILED' | 'SKIPPED';

export interface EmailLogItem {
  id: string;
  createdAt: string;
  kind: EmailKind;
  recipient: string;
  cc?: string | null;
  bcc?: string | null;
  replyTo?: string | null;
  subject: string;
  language: 'en' | 'fr';
  relatedRef?: string | null;
  status: EmailStatus;
  attempts: number;
  lastError?: string | null;
  sentAt?: string | null;
}

export interface EmailLogDetail extends EmailLogItem { htmlBody: string; textBody: string }

export interface EmailLogPage { items: EmailLogItem[]; nextCursor?: string | null }

export function createEmailLogApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/platform/email-log');
  return {
    list: (q: { kind?: EmailKind; status?: EmailStatus; q?: string; cursor?: string; limit?: number } = {}) => m.get<EmailLogPage>('', q),
    get: (id: string) => m.get<EmailLogDetail>(`/${enc(id)}`),
  };
}

export type EmailLogApi = ReturnType<typeof createEmailLogApi>;
