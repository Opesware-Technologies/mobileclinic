package com.opeshealth.platform.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The role and permission catalogue exactly as the TypeScript defines it (pure data, no I/O).
 * <ul>
 *   <li>{@link #ROLES}: INITIAL_RBAC_ROLES of src/db/enterpriseFacilityData.ts (6 roles x 7 permissions, same order and labels).</li>
 *   <li>{@link #SERVER_PERMISSIONS}: ROLE_DEFAULT_PERMISSIONS of src/middleware/auth.ts, per Keycloak/JWT role.</li>
 *   <li>{@link #MATRIX_ROLE_OF_JWT_ROLE}: the roleMap of OfflineSqlEngine.hasClinicalPhiExportPrivilege (saas_admin to super_admin,
 *       admin to facility_director, clinician to senior_doctor; the TypeScript picks triage_nurse for clinicians whose clinicianRole is
 *       nurse, which a JWT does not carry: owner decision, see docs/ROLE_MIGRATION_PLAN.md).</li>
 *   <li>Legacy markers {@code legacy.role.<r>}: let the placeholder checks of existing modules be expressed as permissions unchanged.</li>
 * </ul>
 */
public final class RoleCatalogueDefaults {
    private RoleCatalogueDefaults() {}

    public record PermissionDef(String code, String label) {}

    public record RoleDef(String roleKey, String name, String badge, String description, Set<String> allowed) {}

    /** The 7 matrix permissions in TypeScript order. */
    public static final List<PermissionDef> MATRIX_PERMISSIONS = List.of(
            new PermissionDef("manage_tenants", "Provision New Facility Tenant Nodes"),
            new PermissionDef("modify_tariffs", "Update National Tariff & Accounting Rules"),
            new PermissionDef("manage_hr", "Manage Staff Employee Lifecycle"),
            new PermissionDef("forensic_audit", "View SHA-256 Forensic Audit Trail"),
            new PermissionDef("clinical_consult", "Conduct Clinical Consultations"),
            new PermissionDef("dispense_pharmacy", "Authorize & Dispense Pharmaceuticals"),
            new PermissionDef("CLINICAL_PHI_EXPORT", "Access & Export Raw Identified Clinical PHI"));

    public static final List<RoleDef> ROLES = List.of(
            new RoleDef("super_admin", "National / Super Administrator", "HQ Level",
                    "Full disaster recovery, SQLite migration, encryption keys, and multi-tenant provisioning.",
                    Set.of("manage_tenants", "modify_tariffs", "manage_hr", "forensic_audit", "clinical_consult", "dispense_pharmacy", "CLINICAL_PHI_EXPORT")),
            new RoleDef("facility_director", "Medical Superintendent / Facility Director", "Facility Level",
                    "District hospital executive with governance over revenue, staff roster, and facility configurations.",
                    Set.of("modify_tariffs", "manage_hr", "forensic_audit", "clinical_consult", "CLINICAL_PHI_EXPORT")),
            new RoleDef("senior_doctor", "Senior Clinician / Medical Doctor", "Clinical MD",
                    "Inpatient and outpatient medical care, diagnostic lab orders, prescriptions, and clinical sign-off.",
                    Set.of("clinical_consult")),
            new RoleDef("triage_nurse", "Triage Nurse / Ward Supervisor", "Nursing Care",
                    "Patient vital signs, MEWS intake, preconsultation queue, and ward bed nursing administration.",
                    Set.of()),
            new RoleDef("pharmacist", "Chief Pharmacist / Stock Manager", "Pharmacy Central",
                    "CENAME stock reception, FEFO batch tracking, cold-chain inspection, and drug dispensing.",
                    Set.of("dispense_pharmacy")),
            new RoleDef("cashier", "Billing Officer / Cashier", "Finance Desk",
                    "Invoice reconciliation, Orange/MTN MoMo collection, cash payments, and receipt generation.",
                    Set.of()));

    /** ROLE_DEFAULT_PERMISSIONS of src/middleware/auth.ts (fixed, not tenant-editable, as in the TypeScript). */
    public static final Map<String, Set<String>> SERVER_PERMISSIONS = Map.of(
            "saas_admin", Set.of("RESEARCH_DEID_EXPORT", "CLINICAL_PHI_EXPORT", "ROTATE_STUDY_SALT", "FHIR_INGEST"),
            "admin", Set.of("RESEARCH_DEID_EXPORT", "CLINICAL_PHI_EXPORT", "FHIR_INGEST"),
            "clinician", Set.of("RESEARCH_DEID_EXPORT"),
            "patient", Set.of(),
            "fhir_partner", Set.of("FHIR_INGEST"));

    /** Keycloak/JWT role to the matrix role it stands for (a JWT role absent here has no matrix role). */
    public static final Map<String, String> MATRIX_ROLE_OF_JWT_ROLE = Map.of(
            "saas_admin", "super_admin", "admin", "facility_director", "clinician", "senior_doctor",
            "triage_nurse", "triage_nurse", "pharmacist", "pharmacist", "cashier", "cashier");

    /**
     * Inverse of {@link #MATRIX_ROLE_OF_JWT_ROLE}: the LOGIN role a catalogue role stands for (D236, identity bridge finding F1). A token carries login roles
     * (admin, clinician, ...) that the module checks understand; the catalogue roles triage_nurse, pharmacist and cashier now map to the
     * DESK login roles of the same name (D760); lab_technician and radiographer are login roles only (no catalogue role).
     */
    public static final Map<String, String> JWT_ROLE_OF_MATRIX_ROLE = Map.of("super_admin", "saas_admin", "facility_director", "admin", "senior_doctor", "clinician",
            "triage_nurse", "triage_nurse", "pharmacist", "pharmacist", "cashier", "cashier");

    /**
     * DESK login roles (D760): staff who run ONE desk of the clinic workflow and nothing else. Each is allowed only its own worklist queue and the actions on it
     * (see docs/AUTHORIZATION_MATRIX.md); never a clinician, admin, research or partner right. A tenant admin may grant them
     * (IdentityPolicy.DEFAULT_GRANTABLE; configurable placeholder, docs/CLINICAL_REVIEW_TODO.md).
     */
    public static final Set<String> DESK_ROLES = Set.of("triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer");

    /** Every JWT role the platform recognises (KeycloakJwtConverter.KNOWN_ROLES). */
    public static final Set<String> JWT_ROLES = Set.of("saas_admin", "research_officer", "admin", "clinician", "patient", "fhir_partner",
            "triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor", "ward_nurse");   // feat/rbac-tightening: + ward_nurse; feat/workspaces D6: + pharmacy_assistant; feat/audit-trail: + auditor (read-only audit); D831: + hr_payroll (salary configuration; not a desk role); + accountant (finance READ only, no writes)

    public static final String LEGACY_PREFIX = "legacy.role.";

    public static String legacyPermission(String placeholderRole) { return LEGACY_PREFIX + placeholderRole; }

    public static Map<String, RoleDef> rolesByKey() {
        Map<String, RoleDef> m = new LinkedHashMap<>();
        for (RoleDef r : ROLES) m.put(r.roleKey(), r);
        return m;
    }
}
