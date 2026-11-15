package com.opeshealth.registers.domain;

import static com.opeshealth.registers.domain.Registers.flow;
import static com.opeshealth.registers.domain.Registers.plain;

import com.opeshealth.registers.domain.Registers.RegisterModule;
import java.util.List;
import java.util.Optional;

/**
 * The blueprint modules served as configurable registers, in build order (simplest first, D650). Form names are copied from the blueprint Part 2 checklists;
 * states from the blueprint flow table. Modules the blueprint lists no form for carry the single generic governance form.
 */
public final class RegisterModules {
    private RegisterModules() {}

    public static final String GENERIC = "generic";

    public static final List<RegisterModule> ALL = List.of(
            // module 83 Data Warehouse & Master Data (blueprint lists no form): master lists are the clinic-configurable catalogues
            new RegisterModule("data_master", 83, "Data Warehouse & Master Data", "platform-governance", List.of(plain(GENERIC, "Master data / data quality record"))),
            // module 100 Clinical Photography & Media (2.41)
            new RegisterModule("clinical_media", 100, "Clinical Photography & Media Management", "clinical-records", List.of(
                    plain("capture_log", "Clinical Photo / Video Capture Log"), plain("access_disclosure_log", "Media Access & Disclosure Log"))),
            // module 79 Health Information Management (2.32); flow line: chart requested, tracked out and in
            new RegisterModule("health_information_mgmt", 79, "Health Information Management (Medical Records)", "platform-governance", List.of(
                    flow("record_request_chart_tracer", "Medical Record Request & Chart Tracer Card", "requested", "tracked_out", "tracked_in"),
                    plain("record_amendment_request", "Record Correction / Amendment Request"),
                    plain("completeness_audit", "Medical Record Completeness & Delinquency Audit Checklist"),
                    plain("retention_destruction_certificate", "Record Retention & Destruction Certificate"))),
            // module 96 Long-Term Care (2.38)
            new RegisterModule("long_term_care", 96, "Long-Term Care & Nursing Homes", "clinical-records", List.of(
                    plain("resident_admission_assessment", "Resident Admission Assessment"), plain("resident_care_plan_review", "Resident Care Plan & Periodic Review"),
                    plain("adl_chart", "Activities of Daily Living (ADL) Chart"), plain("family_visit_log", "Family Visit & Communication Log"))));

    public static Optional<RegisterModule> byKey(String key) { return ALL.stream().filter(m -> m.key().equals(key)).findFirst(); }

    public static RegisterModule require(String key) { return byKey(key).orElseThrow(() -> new IllegalArgumentException("unknown register module " + key)); }
}
