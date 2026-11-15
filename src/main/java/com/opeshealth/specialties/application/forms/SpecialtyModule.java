package com.opeshealth.specialties.application.forms;

import java.util.Set;

/**
 * Static definition of one specialty clinic module built on the shared form-record engine (Pass 11a). Every value is a constant
 * chosen in code (table and event names are never user input).
 *
 * @param key           module key, also the path segment and the flag suffix ({@code api.<key>})
 * @param table         qualified table holding the module's records
 * @param formTypes     the blueprint form codes this module records
 * @param facilityLevelTypes form codes that are not about one patient (patientId absent, facilityId required)
 * @param regimenLinked whether records may reference the clinic-configured regimen catalogue (oncology only)
 */
public record SpecialtyModule(String key, String table, Set<String> formTypes, Set<String> facilityLevelTypes, boolean regimenLinked) {
    /** Placeholder roles (D37): record = clinician; read and reports = admin|clinician. Platform staff (saas_admin) are excluded from clinical records. */
    public static final Set<String> WRITE_ROLES = Set.of("clinician");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");

    public SpecialtyModule {
        formTypes = Set.copyOf(formTypes);
        facilityLevelTypes = Set.copyOf(facilityLevelTypes);
        if (!formTypes.containsAll(facilityLevelTypes)) throw new IllegalArgumentException("facility-level types must be form types");
    }

    public String flag() { return "api." + key; }
    public String aggregateType() { return key + "_form_record"; }
    public String event(String verb) { return "specialties." + key + ".record_" + verb; }
}
