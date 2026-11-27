package com.opeshealth.platform.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Catalogue of API products a key can be scoped to. Names are exactly the {@code x-opes-product} values of
 * openapi/opes-v1.json (a parity test keeps them aligned). The path map is deny-by-default: a path that is not
 * listed belongs to no product, so no API key can reach it. The {@code platform} product (key management, flags,
 * usage) is deliberately NOT grantable: those endpoints are for a tenant admin's own login only.
 */
public final class ApiProducts {
    /** read = GET/HEAD; write = every other method (write also allows read). */
    public enum Access {
        READ, WRITE;

        public String db() { return name().toLowerCase(); }

        public static Access fromDb(String v) { return valueOf(v.toUpperCase()); }

        public boolean allows(Access needed) { return this == WRITE || needed == READ; }
    }

    public static final Set<String> PRODUCTS = Set.of(
            "analytics-ai", "billing-claims", "de-identified-research-data", "billing-payments", "clinical-records", "e-prescribing-pharmacy", "hr-payroll",
            "inpatient-ward-management", "lab-imaging-results", "patient-health-id", "patient-messaging",
            "platform-governance", "public-health-surveillance", "resource-scheduling", "specialty-programs");

    private static final Map<String, String> PREFIXES = new LinkedHashMap<>();

    static {
        String api = "/api/v1/";
        PREFIXES.put(api + "patient-access/insurance-policies", "billing-claims");
        PREFIXES.put(api + "patient-access/gateway", "patient-health-id");
        for (String r : new String[] {"patients", "numbering", "migrations", "duplicate-candidates", "merge-requests", "portal-links", "portal", "patient-lookup", "wristbands", "health-id-tags", "portal-policy", "registrations"}) PREFIXES.put(api + "patient-access/" + r, "patient-health-id");
        PREFIXES.put(api + "analytics-ai", "analytics-ai");
        for (String r : new String[] {"licensing-agreements", "pipelines", "scrubbing-logs", "deid-exports", "migrations", "interop-partners", "pharmacy-dispensations", "study-salts", "fhir", "pharmacy-exports"}) PREFIXES.put(api + "research-ctms/" + r, "de-identified-research-data");
        PREFIXES.put(api + "outpatient-clinical", "clinical-records");
        for (String r : new String[] {"stock-lots", "stock-shortfalls", "stock-summaries", "migrations", "stock-dispenses", "stock-item-thresholds", "stock-counts", "medication-safety"}) PREFIXES.put(api + "orders-medication/" + r, "e-prescribing-pharmacy");
        PREFIXES.put(api + "orders-medication/emar", "e-prescribing-pharmacy");
        PREFIXES.put(api + "orders-medication/portal", "e-prescribing-pharmacy");   // patient portal: own active prescriptions
        PREFIXES.put(api + "governance/portal", "platform-governance");          // patient portal: own generated documents
        for (String r : new String[] {"stock-lots", "stock-shortfalls", "stock-summaries", "migrations", "stock-dispenses", "stock-item-thresholds", "stock-counts"}) PREFIXES.put(api + "orders-medication/" + r, "e-prescribing-pharmacy");
        PREFIXES.put(api + "diagnostics", "lab-imaging-results");
        PREFIXES.put(api + "inpatient-acute", "inpatient-ward-management");
        PREFIXES.put(api + "specialties", "specialty-programs");
        PREFIXES.put(api + "standards-pack/behavioural-health", "specialty-programs");
        PREFIXES.put(api + "standards-pack/rehabilitation", "specialty-programs");
        PREFIXES.put(api + "standards-pack/clinical-nutrition", "clinical-records");
        PREFIXES.put(api + "standards-pack/dermatology-wound-care", "clinical-records");
        PREFIXES.put(api + "standards-pack/fertility-ivf", "clinical-records");
        PREFIXES.put(api + "standards-pack/sports-pain-integrative", "clinical-records");
        PREFIXES.put(api + "standards-pack/transplant-management", "clinical-records");
        PREFIXES.put(api + "standards-pack/home-health-palliative", "clinical-records");
        PREFIXES.put(api + "standards-pack/occupational-health", "clinical-records");
        PREFIXES.put(api + "standards-pack/forensic-medico-legal", "clinical-records");
        PREFIXES.put(api + "standards-pack/chw-mobile", "public-health-surveillance");
        PREFIXES.put(api + "standards-pack/contact-centre", "clinical-records");
        PREFIXES.put(api + "standards-pack/clinical-coding-cdi", "platform-governance");
        PREFIXES.put(api + "standards-pack/budgeting-treasury-assets", "platform-governance");
        PREFIXES.put(api + "standards-pack/charity-donor-grants", "platform-governance");
        PREFIXES.put(api + "public-health", "public-health-surveillance");
        PREFIXES.put(api + "patient-engagement", "patient-messaging");
        PREFIXES.put(api + "revenue-cycle", "billing-payments");
        for (String r : new String[] {"bookings", "resources", "migrations", "emergency-broadcasts", "emergency-codes", "facility-account"}) PREFIXES.put(api + "hospital-operations/" + r, "resource-scheduling");
        // care workflow (D370, D380): the role worklists and the actions on them are clinical records, not resource scheduling
        for (String r : new String[] {"queues", "worklist-items", "check-ins", "admission-requests", "administrations"}) PREFIXES.put(api + "hospital-operations/" + r, "clinical-records");
        // D600 operational registers (one URL segment per module)
        for (String r : new String[] {"medical-waste", "facility-preparedness", "patient-transport", "ambulance-fleet", "visitor-security"}) PREFIXES.put(api + r, "resource-scheduling");
        PREFIXES.put(api + "mortuary", "clinical-records");   // names and bodies of deceased patients
        PREFIXES.put(api + "retention-policy", "clinical-records");
        PREFIXES.put(api + "partner-ecosystem", "resource-scheduling");
        for (String r : new String[] {"lab-interface", "imaging", "partner-bindings"}) PREFIXES.put(api + "device-interop/" + r, "lab-imaging-results");   // analyser results, imaging study references, partner bindings
        PREFIXES.put(api + "device-interop/remote-monitoring", "clinical-records");   // patient vital signs
        for (String r : new String[] {"staff-learning", "medical-education"}) PREFIXES.put(api + r, "hr-payroll");
        for (String r : new String[] {"payslips", "staff-employees", "staff-shifts", "staff-credentials", "staff-profiles", "staff-profile-settings", "staff-id-prefixes", "migrations", "pay-scales", "pay-period-settings", "pay-configurations", "pay-changes", "payroll-runs"}) PREFIXES.put(api + "workforce/" + r, "hr-payroll");
        for (String r : new String[] {"migrations", "audit-log-entries", "platform-audit-entries", "change-requests", "form-submissions", "forms", "terminology-concepts", "terminology-imports", "workflow-rules", "generated-documents"}) PREFIXES.put(api + "governance/" + r, "platform-governance");
        for (String r : new String[] {"payslips", "staff-employees", "staff-shifts", "migrations", "pay-scales", "pay-period-settings", "pay-configurations", "pay-changes", "payroll-runs"}) PREFIXES.put(api + "workforce/" + r, "hr-payroll");
        for (String r : new String[] {"migrations", "audit-log-entries", "platform-audit-entries", "change-requests", "form-submissions", "forms", "terminology-concepts", "terminology-imports", "workflow-rules", "generated-documents", "quality-incidents", "quality-capas", "quality-severity-levels"}) PREFIXES.put(api + "governance/" + r, "platform-governance");
        for (String r : new String[] {"migrations", "audit-log-entries", "platform-audit-entries", "change-requests", "form-submissions", "forms", "terminology-concepts", "terminology", "terminology-imports", "workflow-rules", "generated-documents"}) PREFIXES.put(api + "governance/" + r, "platform-governance");
        for (String r : new String[] {"migrations", "audit-log-entries", "platform-audit-entries", "change-requests", "form-submissions", "forms", "terminology-concepts", "terminology-imports", "workflow-rules", "generated-documents", "e-signatures", "access-reviews"}) PREFIXES.put(api + "governance/" + r, "platform-governance");
        // configurable register modules (D650): product per module, whole module prefix
        PREFIXES.put(api + "governance/document-templates", "platform-governance");
        PREFIXES.put(api + "governance/document-branding", "platform-governance");
        for (String r : new String[] {"audit", "disclosures", "patients", "actors"}) PREFIXES.put(api + "governance/" + r, "platform-governance");   // feat/audit-trail: activity, settings, disclosure reports   // train 3: declared in openapi/opes-v1.json, was missing here
        PREFIXES.put(api + "workforce/payroll-summary", "hr-payroll");                // finance segregation (#329): declared in the spec, was missing here
        PREFIXES.put(api + "workforce/my-achievements", "hr-payroll");               // staff achievements (#338): declared in the spec
        for (String r : new String[] {"staff-profiles", "staff-profile-settings", "staff-id-prefixes"}) PREFIXES.put(api + "workforce/" + r, "hr-payroll"); // staff ID + profile (#337)
        PREFIXES.put(api + "data-master", "platform-governance");
        PREFIXES.put(api + "health-information-mgmt", "platform-governance");
        PREFIXES.put(api + "clinical-media", "clinical-records");
        PREFIXES.put(api + "telehealth", "clinical-records");   // module 47 video consultation
        PREFIXES.put(api + "clinical-photography", "clinical-records");   // module 100 media registry
        PREFIXES.put(api + "long-term-care", "clinical-records");
        PREFIXES.put(api + "school-health", "clinical-records");
        PREFIXES.put(api + "correctional-health", "clinical-records");
        PREFIXES.put(api + "committees-policies", "platform-governance");
        PREFIXES.put(api + "patient-relations", "clinical-records");
        PREFIXES.put(api + "infection-control", "clinical-records");
        PREFIXES.put(api + "medico-legal-roi", "clinical-records");
        PREFIXES.put(api + "document-services", "platform-governance");
        PREFIXES.put(api + "vigilance", "clinical-records");
        PREFIXES.put(api + "analytics-bi", "analytics-ai");
        PREFIXES.put(api + "policy-control", "platform-governance");
        PREFIXES.put(api + "document-verification", "platform-governance");
        PREFIXES.put(api + "release-of-information", "clinical-records");
        PREFIXES.put(api + "chart-tracking", "platform-governance");
        PREFIXES.put(api + "social-work", "clinical-records");
        PREFIXES.put(api + "resident-care", "clinical-records");
        PREFIXES.put(api + "school-screening", "clinical-records");
        PREFIXES.put(api + "sick-call", "clinical-records");
        PREFIXES.put(api + "adr-reporting", "clinical-records");
        PREFIXES.put(api + "master-data-items", "platform-governance");
        PREFIXES.put(api + "population-health", "analytics-ai");
        PREFIXES.put(api + "clinical-reports", "analytics-ai");
        /*MODC*/
        PREFIXES.put(api + "biomedical-equipment", "resource-scheduling");
        PREFIXES.put(api + "inventory-procurement", "resource-scheduling");
        // configurable blueprint modules 34-63 (D552): one product per module, whole module prefix
        PREFIXES.put(api + "linen-laundry", "resource-scheduling");
        PREFIXES.put(api + "housekeeping", "resource-scheduling");
        PREFIXES.put(api + "cssd", "resource-scheduling");
        PREFIXES.put(api + "budgeting-treasury-assets", "platform-governance");
        PREFIXES.put(api + "charity-donor-grants", "platform-governance");
        PREFIXES.put(api + "clinical-coding-cdi", "platform-governance");
        PREFIXES.put(api + "contact-centre", "clinical-records");
        PREFIXES.put(api + "chw-mobile", "public-health-surveillance");
        PREFIXES.put(api + "immunisation-cold-chain", "public-health-surveillance");
        PREFIXES.put(api + "disease-surveillance", "public-health-surveillance");
        PREFIXES.put(api + "malaria-register", "public-health-surveillance");
        PREFIXES.put(api + "ncd-register", "public-health-surveillance");
        PREFIXES.put(api + "dermatology-wound-care", "clinical-records");
        PREFIXES.put(api + "sports-pain-integrative", "clinical-records");
        PREFIXES.put(api + "occupational-health", "clinical-records");
        PREFIXES.put(api + "fertility-ivf", "clinical-records");
        PREFIXES.put(api + "forensic-medico-legal", "clinical-records");
        PREFIXES.put(api + "transplant-management", "clinical-records");
        PREFIXES.put(api + "clinical-nutrition", "clinical-records");
        PREFIXES.put(api + "home-health-palliative", "clinical-records");
        PREFIXES.put(api + "dietary-food-services", "resource-scheduling");
        /*MODC-END*/
        // D5400: standards-based typed depth of modules 60-69, 72, 73, 75 (same product as the module's own registers)
        PREFIXES.put(api + "operations-pack/cssd", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/housekeeping", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/dietary-food-services", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/linen-laundry", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/medical-waste", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/mortuary", "clinical-records");
        PREFIXES.put(api + "operations-pack/patient-transport", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/ambulance-fleet", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/visitor-security", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/facility-preparedness", "resource-scheduling");
        PREFIXES.put(api + "operations-pack/staff-learning", "hr-payroll");
        for (String r : new String[] {"my-shifts", "my-time-off", "my-unavailability", "staff-unavailability", "shift-swaps", "shift-self-service-config", "time-off-requests"}) PREFIXES.put(api + "workforce/" + r, "hr-payroll"); // my shifts (#340)
        PREFIXES.put(api + "operations-pack/medical-education", "hr-payroll");
        PREFIXES.put(api + "operations-pack/infection-control", "clinical-records");
        PREFIXES.put(api + "care-plans", "clinical-records");   // care plans (staff and patient portal paths)
    }

    private ApiProducts() {}

    /** The product of a request path, or empty (deny). Matches whole path segments only. */
    public static Optional<String> productFor(String path) {
        if (path == null || !path.startsWith("/api/v1/") || path.contains("..") || path.contains("//")) return Optional.empty();
        for (var e : PREFIXES.entrySet()) {
            String p = e.getKey();
            if (path.equals(p) || path.startsWith(p + "/")) return Optional.of(e.getValue());
        }
        return Optional.empty();
    }

    public static Access accessFor(String httpMethod) {
        return "GET".equalsIgnoreCase(httpMethod) || "HEAD".equalsIgnoreCase(httpMethod) ? Access.READ : Access.WRITE;
    }
}
