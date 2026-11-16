package com.opeshealth.platform.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * W4/W5 (D1120-D1122): the standing of a tenant's PLATFORM billing, decided from per-contract data only. No grace period and no consequence is compiled here: a term that
 * nobody configured is UNCONFIGURED and never restricts anyone. READ_ONLY is the only restriction, and it never covers emergency care or existing records (see {@link BillingSafePaths}).
 */
public final class BillingStanding {
    private BillingStanding() {}

    public enum State { UNCONFIGURED, CURRENT, GRACE, READ_ONLY, OVERDUE_NO_RESTRICTION }

    public static final String NOTIFY_ONLY = "notify_only";
    public static final String READ_ONLY_ACTION = "read_only";

    public record Standing(State state, Instant graceEndsAt, Instant overdueSince) {
        public static final Standing UNCONFIGURED = new Standing(State.UNCONFIGURED, null, null);
        public boolean restrictsWrites() { return state == State.READ_ONLY; }
    }

    /** {@code graceDays} and {@code action} null = the contract set nothing (UNCONFIGURED). {@code overdueSince} null = nothing overdue. */
    public static Standing evaluate(Integer graceDays, String action, Instant overdueSince, Instant now) {
        if (graceDays == null || action == null) return new Standing(State.UNCONFIGURED, null, overdueSince);
        if (overdueSince == null) return new Standing(State.CURRENT, null, null);
        Instant ends = overdueSince.plus(Duration.ofDays(graceDays));
        if (now.isBefore(ends)) return new Standing(State.GRACE, ends, overdueSince);
        return new Standing(READ_ONLY_ACTION.equals(action) ? State.READ_ONLY : State.OVERDUE_NO_RESTRICTION, ends, overdueSince);
    }
}
