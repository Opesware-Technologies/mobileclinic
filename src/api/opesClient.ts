/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Thin typed client for the new Spring Boot API (/api/v1). NOT wired into any component yet:
 * the React app keeps using Express/offline storage until a module is switched per tenant.
 * Every module switch defaults to OFF.
 */
import type { components } from './generated/opes-v1';
import { reportAuthProblem } from './authState';

export type ApiModule =
  | 'patient_access' | 'outpatient_clinical' | 'orders_medication' | 'diagnostics' | 'inpatient_acute'
  | 'specialties' | 'public_health' | 'patient_engagement' | 'revenue_cycle' | 'hospital_operations'
  | 'workforce' | 'governance' | 'research_ctms' | 'analytics_ai' | 'platform_admin' | 'keys' | 'webhooks' | 'export_jobs'
  | 'data_master' | 'clinical_media' | 'health_information_mgmt' | 'long_term_care'
  | 'school_health' | 'correctional_health' | 'committees_policies' | 'patient_relations'
  | 'infection_control' | 'medico_legal_roi' | 'document_services' | 'vigilance'
  | 'analytics_bi'
  | 'linen_laundry'
  | 'housekeeping' | 'biomedical_equipment' | 'inventory_procurement'
  | 'cssd'
  | 'budgeting_treasury_assets'
  | 'charity_donor_grants'
  | 'clinical_coding_cdi'
  | 'contact_centre'
  | 'chw_mobile'
  | 'immunisation_cold_chain'
  | 'dermatology_wound_care'
  | 'sports_pain_integrative'
  | 'occupational_health'
  | 'fertility_ivf'
  | 'forensic_medico_legal'
  | 'transplant_management'
  | 'clinical_nutrition'
  | 'home_health_palliative'
  | 'dietary_food_services'
  | 'medical_waste' | 'facility_preparedness' | 'staff_learning' | 'medical_education'
  | 'mortuary' | 'patient_transport' | 'ambulance_fleet' | 'visitor_security' | 'quality_incidents' | 'clinical_comms' | 'ctms_studies' | 'ai_services'
  | 'secure_comms' | 'interop_partners'
  | 'mobile_practitioner'
  | 'video_consultation'
  | 'emar' | 'referrals' | 'credit_notes' | 'claims_register' | 'general_ledger' | 'e_signature' | 'access_review'
  | 'platform_subscription' | 'integration_gateway' | 'provider_adapters'
  /*CLINICAL*/
  | 'consent' | 'clinician_inbox' | 'anatomic_pathology' | 'procedure_diagnostics' | 'blood_bank' | 'emergency' | 'theatre' | 'neonatal'
  | 'dental' | 'ophthalmology' | 'ent' | 'oncology' | 'nephrology' | 'cardiology' | 'neurology' | 'behavioural_health' | 'rehabilitation';
  /*CLINICAL-END*/

/** Per-tenant switches delivered by the server (platform.tenant_feature_flags: api.<module>). Absent = OFF. */
export type ModuleFlags = Partial<Record<ApiModule, boolean>>;

export function isApiModuleEnabled(flags: ModuleFlags | null | undefined, module: ApiModule): boolean {
  return flags?.[module] === true;
}

export interface ApiClientOptions {
  baseUrl: string;
  getToken: () => Promise<string | null>;
  fetchImpl?: typeof fetch;
}

export class ApiProblem extends Error {
  constructor(public status: number, public problem: components['schemas']['ProblemDetail']) {
    super(problem.detail || problem.title || `HTTP ${status}`);
  }
}

export function createOpesApiClient(opts: ApiClientOptions) {
  const f = opts.fetchImpl ?? fetch;

  async function request<T>(method: string, path: string, body?: unknown, headers: Record<string, string> = {}): Promise<T> {
    const token = await opts.getToken();
    const res = await f(`${opts.baseUrl}${path}`, {
      method,
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    if (!res.ok) {
      let problem: components['schemas']['ProblemDetail'] = { status: res.status };
      try { problem = await res.json(); } catch { /* non-JSON error body */ }
      // D262: one global signed-out / access-refused state. A tenant gate that is OFF (403 FEATURE_NOT_ENABLED) is not a role refusal:
      // the caller handles it (e.g. the ward's bed-controls probe of GET /census), so it never raises the "your role does not allow" banner.
      const p = problem as Record<string, unknown>;
      const gateOff = res.status === 403 && (p.code === 'FEATURE_NOT_ENABLED' || p.title === 'FEATURE_NOT_ENABLED');
      if (!gateOff) reportAuthProblem(res.status, method, path);
      throw new ApiProblem(res.status, problem);
    }
    if (res.status === 204) return undefined as T;
    if ((res.headers?.get?.('content-type') ?? '').startsWith('text/csv')) return (await res.text()) as unknown as T;
    return (await res.json()) as T;
  }

  return {
    /** Low-level call for typed module clients (keeps auth, problem+json handling and 204 support in one place). */
    call: request,
    list: <T>(path: string, cursor?: string, limit = 50) =>
      request<{ items: T[]; nextCursor: string | null }>(
        'GET', `${path}?limit=${limit}${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ''}`),
    get: <T>(path: string, id: string) => request<T>('GET', `${path}/${encodeURIComponent(id)}`),
    create: <T>(path: string, body: unknown, idempotencyKey?: string) =>
      request<T>('POST', path, body, idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}),
    update: <T>(path: string, id: string, version: number, body: unknown) =>
      request<T>('PUT', `${path}/${encodeURIComponent(id)}`, body, { 'If-Match': String(version) }),
  };
}
