/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Readable text for a failed register call. 403 / 409 / 412 / 422 (and 400, which this server uses for validation) each get a plain sentence
 * plus the server's own detail, so the user sees WHY. Never raw stack traces (the client already strips them).
 */
import type { ProblemInfo } from './apiCommon';

export function registerProblemText(p: ProblemInfo, t: (s: string) => string): string {
  switch (p.kind) {
    case 'forbidden': return `${t('Access refused (403): your role is not allowed to do this. Nothing was changed.')} ${p.message}`.trim();
    case 'conflict': return `${t('Conflict (409): the server refused this change.')} ${p.message}`.trim();
    case 'precondition_failed': return `${t('The record was changed by someone else. Reload the list and try again.')} ${p.message}`.trim();
    case 'validation': return `${t('Not accepted (422): the server rejected this input.')} ${p.message}`.trim();
    case 'not_found': return `${t('Not available: the server does not know this item or the module is not enabled for your clinic.')} ${p.message}`.trim();
    case 'network': return t('The server cannot be reached. Nothing was saved. Pressing the button again is safe.');
    default: return p.message;
  }
}
