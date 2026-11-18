package com.opeshealth.public_health.infrastructure;

import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.public_health.application.ImmunisationScheduleSource;
import com.opeshealth.public_health.application.StdException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Reads the clinic-imported immunisation schedule through module 24's application API (no table of another module is touched, no schedule is copied). */
public class PaediatricImmunisationScheduleSource implements ImmunisationScheduleSource {
    private final PaediatricsService paediatrics;

    public PaediatricImmunisationScheduleSource(PaediatricsService paediatrics) { this.paediatrics = paediatrics; }

    @Override
    public Optional<Schedule> active(TenantContext ctx) {
        return paediatrics.activeImmunisationSchedule(ctx).map(s -> new Schedule(s.id(), s.source(), s.versionLabel(),
                s.doses().stream().map(d -> new Dose(d.vaccineCode(), d.doseNumber(), d.label(), d.minAgeDays(), d.dueAgeDays(), d.overdueAfterDays(), d.minIntervalDays())).toList()));
    }

    @Override
    public Optional<List<DueItem>> assess(TenantContext ctx, LocalDate dateOfBirth, LocalDate asOf, List<Given> given) {
        try {
            return paediatrics.assessAgainstActiveSchedule(ctx, dateOfBirth, asOf, given.stream().map(g -> new PaediatricsService.GivenIn(g.vaccine(), g.dose(), g.date())).toList())
                    .map(l -> l.stream().map(d -> new DueItem(d.vaccineCode(), d.doseNumber(), d.label(), d.status(), d.dueOn(), d.overdueFrom(), d.givenOn())).toList());
        } catch (InpatientException e) {
            throw new StdException(StdException.Kind.INVALID, e.getMessage());
        }
    }
}
