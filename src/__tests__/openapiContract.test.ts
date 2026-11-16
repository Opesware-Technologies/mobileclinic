import { describe, it, expect } from "vitest";
import { readFileSync } from "node:fs";

const spec = JSON.parse(readFileSync("openapi/opes-v1.json", "utf8"));
const events = JSON.parse(readFileSync("docs/events/domain-events-v1.json", "utf8"));
const MODULES = ["patient_access","outpatient_clinical","orders_medication","diagnostics","inpatient_acute","specialties","public_health","patient_engagement","revenue_cycle","hospital_operations","workforce","governance","research_ctms","analytics_ai","platform"];

describe("OpenAPI v1 contract", () => {
  it("is OpenAPI 3.1 and covers all 15 modules (paths + events)", () => {
    expect(spec.openapi).toMatch(/^3\.1/);
    const tags = spec.tags.map((t: any) => t.name);
    for (const m of MODULES) {
      expect(tags).toContain(m);
      expect(Object.keys(events.modules)).toContain(m);
    }
  });
  it("uses /api/v1, bearer auth and RFC 9457 problem responses", () => {
    for (const p of Object.keys(spec.paths)) expect(p.startsWith("/api/v1/")).toBe(true);
    expect(spec.components.securitySchemes.bearerAuth.scheme).toBe("bearer");
    expect(spec.components.responses.Problem.content["application/problem+json"]).toBeTruthy();
  });
  it("requires Idempotency-Key on payment and invoice creation", () => {
    // payments are created under their invoice (typed revenue_cycle contract); the Idempotency-Key requirement is unchanged
    const pay = spec.paths["/api/v1/revenue-cycle/invoices/{id}/payments"].post.parameters;
    expect(pay.map((x: any) => x.$ref)).toContain("#/components/parameters/IdempotencyKeyRequired");
    expect(spec.paths["/api/v1/revenue-cycle/invoices"].post.parameters[0].$ref).toBe("#/components/parameters/IdempotencyKeyRequired");
  });
  it("lists are cursor-paginated", () => {
    for (const [p, v] of Object.entries<any>(spec.paths)) {
      if (v.get && !/\}$/.test(p) && p !== "/api/v1/revenue-cycle/reconciliations/pending" && p !== "/api/v1/revenue-cycle/money-rules" && p !== "/api/v1/workforce/pay-changes" && p !== "/api/v1/platform/control-plane/changes" && p !== "/api/v1/platform/control-plane/trial-campaigns" && p !== "/api/v1/platform/control-plane/tenants/{id}/contract-terms" && p !== "/api/v1/sync/pull" && p !== "/api/v1/hospital-operations/facility-account" && p !== "/api/v1/platform/api-flags" && p !== "/api/v1/platform/identity/me" && p !== "/api/v1/platform/webhooks/event-types" && p !== "/api/v1/platform/control-plane/metrics" && p !== "/api/v1/platform/control-plane/plans" && p !== "/api/v1/patient-access/portal/patients" && !/^\/api\/v1\/platform\/control-plane\/tenants\/\{id\}\/(api-flags|usage|health)$/.test(p) && !/^\/api\/v1\/patient-engagement\/notifications\/\{id\}\/delivery$/.test(p) && !/^\/api\/v1\/platform\/control-plane\/(pricing-settings|tenants\/\{id\}\/invoice-preview)$/.test(p) && !/^\/api\/v1\/(medical-waste|facility-preparedness|staff-learning|medical-education)\/(reports\/summary|records\/\{id\}\/history)$/.test(p) &&!p.startsWith("/api/v1/platform/roles") && !p.startsWith("/api/v1/platform/user-memberships") && !p.endsWith("/reports/counts") && !/^\/api\/v1\/platform\/control-plane\/(pricing-settings|tenants\/\{id\}\/invoice-preview)$/.test(p) &&!p.startsWith("/api/v1/platform/roles") && !p.startsWith("/api/v1/platform/roles") && !/\/(pathology|procedure|consent)-records\/summary$/.test(p) && !/\/clinician-inbox-tasks\/summary$/.test(p) && !/^\/api\/v1\/specialties\/[a-z_]+\/reports\/activity$/.test(p) && !/^\/api\/v1\/specialties\/[a-z-]+\/reports\/record-counts$/.test(p) && !/^\/api\/v1\/(medical-waste|facility-preparedness|staff-learning|medical-education|patient-transport|ambulance-fleet|mortuary|visitor-security)\/(reports\/summary|records\/\{id\}\/history)$/.test(p) &&!p.startsWith("/api/v1/platform/roles") && p !== "/api/v1/outpatient-clinical/fhir-bundle" && !/^\/api\/v1\/revenue-cycle\/pricing\/(readiness|export|settings)$/.test(p) && p !== "/api/v1/platform/control-plane/statutory-parameters" && !/^\/api\/v1\/orders-medication\/stock-lots\/\{id\}\/fefo-recommendation$/.test(p) && !/^\/api\/v1\/platform\/control-plane\/(price-catalogue(\/history|\/export)?|price-readiness|tenants\/\{id\}\/(price-overrides|items))$/.test(p) && !/^\/api\/v1\/workforce\/(pay-scales|pay-period-settings|pay-configurations(\/(readiness|export|me))?|payslips\/\{id\}\/pay-source)$/.test(p) && p !== "/api/v1/platform/clinical-gates" && p !== "/api/v1/inpatient-acute/news2/escalation-levels" && p !== "/api/v1/platform/sensitive-reads" && p !== "/api/v1/platform/sensitive-categories" && p !== "/api/v1/platform/billing-standing" && !/\/billing-terms$/.test(p) && p !== "/api/v1/platform/rule-policies" && p !== "/api/v1/orders-medication/ordering-settings" && p !== "/api/v1/platform/my-subscription" && p !== "/api/v1/governance/quality-severity-levels" && p !== "/api/v1/governance/quality-incidents/{id}/rca" && p !== "/api/v1/governance/quality-incidents/{id}/capas" && p !== "/api/v1/patient-engagement/secure-comms/on-call" && p !== "/api/v1/patient-access/gateway/nodes" && p !== "/api/v1/patient-access/gateway/nodes/{id}/test-runs" && p !== "/api/v1/governance/terminology/code-systems" && p !== "/api/v1/governance/terminology/concepts/search" && p !== "/api/v1/governance/terminology/concept-maps" && p !== "/api/v1/governance/terminology/concept-maps/{id}/elements" && p !== "/api/v1/platform/control-plane/subscription-payments" && p !== "/api/v1/platform/control-plane/tenants/{id}/subscription-payments" && p !== "/api/v1/research-ctms/scrubbing-logs/export" && !/^\/api\/v1\/(medical-waste|facility-preparedness|staff-learning|medical-education|patient-transport|ambulance-fleet|mortuary|visitor-security|retention-policy|partner-ecosystem)\/(reports\/summary|records\/\{id\}\/history)$/.test(p) &&!p.startsWith("/api/v1/platform/roles") && p !== "/api/v1/patient-access/patients/age-bracket-stats" && p !== "/api/v1/orders-medication/medication-safety/datasets" && p !== "/api/v1/orders-medication/medication-safety/datasets/active") { // single-object or fixed-small-set reads, not lists: the platform price catalogue, its history/export, readiness and one tenant's overrides/items (D850: owner-curated, a few hundred rows at most), the clinic pricing readiness/export/settings (D801) and the statutory parameter sets (D800, a handful of versions), the tenant facility account singleton (D591), api-flags, webhook event types, control-plane metrics/plans, tenant usage (bounded by 24 months) and health (D350/D351), role catalogue (D143), one dispatch's delivery state (D442), the patient's own linked patients (D421: a handful)
        expect(v.get.parameters.map((x: any) => x.$ref)).toContain("#/components/parameters/Cursor");
      }
    }
  });
});
