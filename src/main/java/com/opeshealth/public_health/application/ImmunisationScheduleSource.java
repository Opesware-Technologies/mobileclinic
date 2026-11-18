package com.opeshealth.public_health.application;

import com.opeshealth.platform.domain.TenantContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Port to the clinic's ONE imported immunisation schedule (module 24 paediatric reference data, {@code inpatient_acute.paediatric_reference_set}, kind epi_schedule).
 * The immunisation register (module 43) ships no schedule and keeps no copy of its own: vaccines, dose ages, intervals and the due/overdue arithmetic all come from
 * that import, which records its source and version. Empty = nothing imported yet (never defaulted).
 */
public interface ImmunisationScheduleSource {
    record Dose(String vaccine, int dose, String name, int minAgeDays, int dueAgeDays, Integer overdueAfterDays, Integer minIntervalDays) {}
    record Schedule(String id, String source, String version, List<Dose> doses) {}
    record Given(String vaccine, int dose, LocalDate date) {}
    record DueItem(String vaccine, int dose, String name, String status, LocalDate dueFrom, LocalDate overdueFrom, LocalDate givenOn) {}

    Optional<Schedule> active(TenantContext ctx);

    /** Status per scheduled dose (GIVEN, UPCOMING, DUE, OVERDUE); empty when no schedule has been imported. */
    Optional<List<DueItem>> assess(TenantContext ctx, LocalDate dateOfBirth, LocalDate asOf, List<Given> given);

    ImmunisationScheduleSource NONE = new ImmunisationScheduleSource() {
        @Override public Optional<Schedule> active(TenantContext ctx) { return Optional.empty(); }
        @Override public Optional<List<DueItem>> assess(TenantContext ctx, LocalDate dateOfBirth, LocalDate asOf, List<Given> given) { return Optional.empty(); }
    };
}
