package com.opeshealth.orders_medication.domain;

import java.util.logging.Level;
import java.util.logging.Logger;

/** Default {@link PrescribingGuard}: returns "no guard configured" and logs a WARNING each call. It never throws and never blocks. */
final class LoggingNoGuard implements PrescribingGuard {
    private static final Logger LOG = Logger.getLogger(LoggingNoGuard.class.getName());

    @Override
    public Verdict check(String medicationId, Double weightKg, Double mg) {
        LOG.log(Level.WARNING, "PrescribingGuard: no guard configured; dose check skipped for medication {0} (fail-open placeholder, see CLINICAL_REVIEW_TODO)", medicationId);
        return new Verdict(Outcome.NO_GUARD_CONFIGURED, NO_GUARD_REASON);
    }
}
