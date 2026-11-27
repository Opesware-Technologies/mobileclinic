package com.opeshealth.outpatient_clinical.infrastructure.achievements;

import static com.opeshealth.platform.infrastructure.achievements.JdbcStaffWorkSource.Spec.detail;
import static com.opeshealth.platform.infrastructure.achievements.JdbcStaffWorkSource.Spec.distinctPatients;
import static com.opeshealth.platform.infrastructure.achievements.JdbcStaffWorkSource.Spec.rows;

import com.opeshealth.platform.application.achievements.StaffWorkSource;
import com.opeshealth.platform.infrastructure.achievements.JdbcStaffWorkSource;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * "My achievements" read-only port of outpatient_clinical: counts of work the CALLER recorded in this module's own tables (actor column = the verified caller).
 * Counts and patient ids only (ids are de-duplicated into one aggregate by workforce and never returned).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OutpatientStaffWorkConfig {
    /** The metric specs, also used directly by tests. */
    public static List<JdbcStaffWorkSource.Spec> specs() {
        return List.of(
                distinctPatients("triage.patients_triaged", Set.of("triage_nurse"), "outpatient_clinical.triage_vitals", "recorded_by", "recorded_at", null, "patient_id"),
                rows("triage.vitals_sets", Set.of("triage_nurse"), "outpatient_clinical.triage_vitals", "recorded_by", "recorded_at", null, "patient_id"),
                detail("vitals.temperature", Set.of("triage_nurse"), "outpatient_clinical.triage_vitals", "recorded_by", "recorded_at", "temperature_c is not null", "patient_id"),
                detail("vitals.blood_pressure", Set.of("triage_nurse"), "outpatient_clinical.triage_vitals", "recorded_by", "recorded_at", "systolic_bp is not null and diastolic_bp is not null", "patient_id"),
                detail("vitals.spo2", Set.of("triage_nurse"), "outpatient_clinical.triage_vitals", "recorded_by", "recorded_at", "spo2_percent is not null", "patient_id"),
                detail("vitals.pulse", Set.of("triage_nurse"), "outpatient_clinical.triage_vitals", "recorded_by", "recorded_at", "heart_rate is not null", "patient_id"),
                detail("vitals.news2", Set.of("triage_nurse"), "outpatient_clinical.triage_vitals", "recorded_by", "recorded_at", "news2_status = 'computed'", "patient_id"),
                rows("handover.written", Set.of("triage_nurse", "ward_nurse", "clinician"), "outpatient_clinical.shift_handover", "written_by", "written_at", null, "patient_id"),
                distinctPatients("consult.patients_seen", Set.of("clinician"), "outpatient_clinical.encounter", "clinician_actor_id", "created_at", null, "patient_id"),
                rows("consult.encounters", Set.of("clinician"), "outpatient_clinical.encounter", "clinician_actor_id", "created_at", null, "patient_id"),
                rows("results.acknowledged", Set.of("clinician"), "outpatient_clinical.result_acknowledgement", "acknowledged_by", "acknowledged_at", null, "patient_id"),
                rows("appointments.booked", Set.of("clinician"), "outpatient_clinical.appointment", "created_by", "created_at", null, "patient_id"),
                rows("referrals.made", Set.of("clinician"), "outpatient_clinical.referral", "requested_by", "created_at", null, "patient_id"),
                rows("notes.signed", Set.of("clinician"), "outpatient_clinical.progress_note", "author", "signed_at", "status = 'signed'", "patient_id"));
    }

    @Bean
    StaffWorkSource outpatientclinicalStaffWork(JdbcTemplate jdbc) { return source(jdbc); }

    public static StaffWorkSource source(JdbcTemplate jdbc) { return new JdbcStaffWorkSource(jdbc, specs()); }
}
