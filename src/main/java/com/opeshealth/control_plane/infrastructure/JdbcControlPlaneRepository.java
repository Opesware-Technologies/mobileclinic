package com.opeshealth.control_plane.infrastructure;

import com.opeshealth.control_plane.application.ControlPlaneRepository;
import com.opeshealth.control_plane.domain.ControlPlane.Metrics;
import com.opeshealth.control_plane.domain.ControlPlane.Session;
import com.opeshealth.control_plane.domain.Pricing;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Calls the SECURITY DEFINER functions of V1070 (owned by the NOLOGIN platform role). No table of the control plane is reachable by the app role directly. */
public class JdbcControlPlaneRepository implements ControlPlaneRepository {
    private final JdbcTemplate jdbc;

    public JdbcControlPlaneRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void bindActor(String actorId) { jdbc.queryForObject("select set_config('app.platform_actor', ?, true)", String.class, actorId); }

    @Override
    public List<Plan> plans() {
        return jdbc.query("select plan_id, display_name, monthly_fee_xaf from platform.cp_list_plans()",
                (rs, i) -> new Plan(rs.getString(1), rs.getString(2), rs.getObject(3) == null ? null : rs.getLong(3)));
    }

    @Override
    public boolean applyPlanFee(long changeId, String planId, long fee) {
        Integer n = jdbc.queryForObject("select platform.cp_apply_plan_fee(?, ?, ?)", Integer.class, changeId, planId, fee);
        return n != null && n > 0;
    }

    // ---- maker-checker (D1100) ----------------------------------------------------------------------------------------------------
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    @Override
    public long proposeChange(String kind, String subjectKey, java.util.Map<String, Object> payload) {
        try {
            Long id = jdbc.queryForObject("select platform.cp_propose_change(?, ?, ?::jsonb)", Long.class, kind, subjectKey, JSON.writeValueAsString(payload));
            return id == null ? 0 : id;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    @Override
    public List<ChangeRow> changes(Long id, String status, int limit, boolean lock) {
        return jdbc.query("select id, kind, subject_key, payload, status, maker, made_at, checker, decided_at, decision_note, applied_ref from platform.cp_list_changes(?, ?, ?, ?)", (rs, i) -> {
            try {
                Timestamp d = rs.getTimestamp("decided_at");
                return new ChangeRow(rs.getLong("id"), rs.getString("kind"), rs.getString("subject_key"), JSON.readValue(rs.getString("payload"), new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {}),
                        rs.getString("status"), rs.getString("maker"), rs.getTimestamp("made_at").toInstant(), rs.getString("checker"), d == null ? null : d.toInstant(), rs.getString("decision_note"), rs.getString("applied_ref"));
            } catch (java.io.IOException e) { throw new SQLException(e); }
        }, id, status, limit, lock);
    }

    @Override
    public boolean decideChange(long id, String status, String note, String appliedRef) {
        Integer n = jdbc.queryForObject("select platform.cp_decide_change(?, ?, ?, ?)", Integer.class, id, status, note, appliedRef);
        return n != null && n == 1;
    }

    private static java.sql.Date d(java.time.LocalDate x) { return x == null ? null : java.sql.Date.valueOf(x); }
    private static java.time.LocalDate ld(java.sql.Date x) { return x == null ? null : x.toLocalDate(); }
    private static Integer integer(ResultSet rs, String c) throws SQLException { int v = rs.getInt(c); return rs.wasNull() ? null : v; }
    private static Long lng(ResultSet rs, String c) throws SQLException { long v = rs.getLong(c); return rs.wasNull() ? null : v; }

    @Override
    public long applyTrialCampaign(long changeId, TrialCampaignRow t) {
        try {
            Long id = jdbc.queryForObject("select platform.cp_apply_trial_campaign(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Long.class, changeId, t.code(), t.tenantId(), d(t.effectiveFrom()), t.active(), t.label(), d(t.startsOn()), d(t.endsOn()),
                    t.durationDays(), t.creditXaf(), t.eligibility(), t.conversionTerms(), t.note());
            return id == null ? 0 : id;
        } catch (DuplicateKeyException e) {
            throw new DuplicateException("this campaign already has a version with this effective date");
        } catch (DataIntegrityViolationException e) {
            throw new UnknownReferenceException("unknown tenant");
        }
    }

    @Override
    public long applyContractTerms(long changeId, ContractTermsRow c) {
        try {
            Long id = jdbc.queryForObject("select platform.cp_apply_contract_terms(?, ?, ?, ?, ?, ?, ?, ?)", Long.class, changeId, c.tenantId(), d(c.effectiveFrom()), c.active(), c.billingCycle(), c.gracePeriodDays(), c.postGraceAction(), c.note());
            return id == null ? 0 : id;
        } catch (DuplicateKeyException e) {
            throw new DuplicateException("this tenant already has contract terms with this effective date");
        } catch (DataIntegrityViolationException e) {
            throw new UnknownReferenceException("unknown tenant");
        }
    }

    @Override
    public List<TrialCampaignRow> trialCampaigns() {
        return jdbc.query("select * from platform.cp_list_trial_campaigns()", (rs, i) -> new TrialCampaignRow(rs.getLong("id"), rs.getString("code"), rs.getString("tenant_id"), ld(rs.getDate("effective_from")), rs.getBoolean("active"), rs.getString("label"),
                ld(rs.getDate("starts_on")), ld(rs.getDate("ends_on")), integer(rs, "duration_days"), lng(rs, "credit_xaf"), rs.getString("eligibility"), rs.getString("conversion_terms"), rs.getString("note"), rs.getLong("approval_id"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("created_by")));
    }

    @Override
    public List<ContractTermsRow> contractTerms(String tenantId) {
        return jdbc.query("select * from platform.cp_list_contract_terms(?)", (rs, i) -> new ContractTermsRow(rs.getLong("id"), rs.getString("tenant_id"), ld(rs.getDate("effective_from")), rs.getBoolean("active"), rs.getString("billing_cycle"),
                integer(rs, "grace_period_days"), rs.getString("post_grace_action"), rs.getString("note"), rs.getLong("approval_id"), rs.getTimestamp("created_at").toInstant(), rs.getString("created_by")), tenantId);
    }

    @Override
    public Recorded recordSubscriptionPayment(String tenantId, String hospitalName, String planName, long amount, String currency, String provider, String idempotencyKey) {
        try {
            return jdbc.queryForObject("select id, created from platform.cp_record_subscription_payment(?, ?, ?, ?, ?, ?, ?)", (rs, i) -> new Recorded(rs.getLong(1), rs.getBoolean(2)), tenantId, hospitalName, planName, amount, currency, provider, idempotencyKey);
        } catch (DataIntegrityViolationException e) {
            throw new UnknownReferenceException("unknown tenant");
        }
    }

    @Override
    public List<SubscriptionPaymentRow> subscriptionPayments(String tenantId, Long id, int limit) {
        return jdbc.query("select * from platform.cp_list_subscription_payments(?, ?, ?)", (rs, i) -> new SubscriptionPaymentRow(rs.getLong("id"), rs.getString("tenant_id"), rs.getString("hospital_name"), rs.getString("plan_name"),
                rs.getLong("amount"), rs.getString("currency"), rs.getString("provider"), rs.getString("idempotency_key"), rs.getTimestamp("recorded_at").toInstant(), rs.getString("recorded_by")), tenantId, id, limit);
    }

    private static List<String> list(ResultSet rs, String col) throws SQLException {
        Array a = rs.getArray(col);
        return a == null ? List.of() : Arrays.stream((Object[]) a.getArray()).map(String::valueOf).toList();
    }

    private static Instant instant(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    @Override
    public List<TenantRow> tenants(String tenantId, String after, int limit) {
        List<TenantRow> rows = jdbc.query("select * from platform.cp_tenant_rows(?, ?, ?)", (rs, i) -> new TenantRow(rs.getString("tenant_id"), rs.getString("display_name"), rs.getBoolean("is_demo"),
                instant(rs, "created_at"), rs.getString("plan_id"), rs.getString("status"), rs.getObject("monthly_fee_xaf") == null ? null : rs.getLong("monthly_fee_xaf"),
                rs.getString("billing_cycle"), rs.getString("legal_entity"), rs.getString("minsante_code"), rs.getString("category"), rs.getString("region"), rs.getString("district"),
                rs.getString("address"), rs.getObject("bed_capacity") == null ? null : rs.getInt("bed_capacity"), list(rs, "active_modules"), list(rs, "facility_ids"), List.of()), tenantId, after, limit);
        if (rows.isEmpty()) return rows;
        // public facility IDs (V60670), aligned with facility_ids
        java.util.Map<String, String> codes = new java.util.HashMap<>();
        jdbc.execute((java.sql.Connection c) -> {
            try (var ps = c.prepareStatement("select tenant_id, facility_id, public_code from platform.cp_facility_public_codes(?)")) {
                ps.setArray(1, c.createArrayOf("text", rows.stream().map(TenantRow::tenantId).toArray()));
                try (var rs = ps.executeQuery()) { while (rs.next()) codes.put(rs.getString(1) + "\u0000" + rs.getString(2), rs.getString(3)); }
            }
            return null;
        });
        return rows.stream().map(r -> new TenantRow(r.tenantId(), r.displayName(), r.demo(), r.createdAt(), r.planId(), r.status(), r.monthlyFeeXaf(), r.billingCycle(), r.legalEntity(),
                r.minsanteCode(), r.category(), r.region(), r.district(), r.address(), r.bedCapacity(), r.activeModules(), r.facilityIds(),
                r.facilityIds().stream().map(f -> codes.getOrDefault(r.tenantId() + "\u0000" + f, "")).toList())).toList();
    }

    @Override
    public String createFirstAdmin(String tenantId, String subjectId, String displayName, List<String> facilityIds, String reason, Instant now) {
        return jdbc.execute((java.sql.Connection c) -> {
            try (var ps = c.prepareStatement("select platform.cp_create_first_admin(?, ?, ?, ?, ?, ?::timestamptz)")) {
                ps.setString(1, tenantId);
                ps.setString(2, subjectId);
                ps.setString(3, displayName);
                ps.setArray(4, c.createArrayOf("text", facilityIds.toArray()));
                ps.setString(5, reason);
                ps.setTimestamp(6, Timestamp.from(now));
                try (var rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getString(1);
                }
            }
        });
    }

    @Override
    public void provision(Provision p) {
        try {
            jdbc.execute((java.sql.Connection c) -> {
                try (var ps = c.prepareStatement("select platform.cp_provision(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::timestamptz)")) {
                    Object[] v = {p.tenantId(), p.displayName(), p.demo(), p.facilityId(), p.facilityName(), p.facilityLevel(), p.legalEntity(), p.minsanteCode(), p.category(), p.region(),
                            p.district(), p.address(), p.directorName(), p.directorEmail(), p.directorPhone(), p.adminEmail(), p.adminName(), p.bedCapacity()};
                    int k = 1;
                    for (Object o : v) ps.setObject(k++, o);
                    ps.setArray(k++, c.createArrayOf("text", p.activeModules().toArray()));
                    ps.setString(k++, p.planId());
                    ps.setString(k++, p.status());
                    ps.setLong(k++, p.monthlyFeeXaf());
                    ps.setString(k++, p.billingCycle());
                    ps.setTimestamp(k, Timestamp.from(p.now()));
                    ps.execute();
                    return null;
                }
            });
        } catch (DuplicateKeyException e) {
            throw new DuplicateException("duplicate");
        } catch (DataIntegrityViolationException e) {
            throw new UnknownReferenceException("unknown reference");
        }
    }

    @Override
    public List<String> setFacilityProfile(String tenantId, String facilityId, String facilityType, List<String> services, Instant now) {
        return jdbc.execute((java.sql.Connection c) -> {
            try (var ps = c.prepareStatement("select platform.cp_set_facility_profile(?, ?, ?, ?, ?::timestamptz)")) {
                ps.setString(1, tenantId); ps.setString(2, facilityId); ps.setString(3, facilityType);
                ps.setArray(4, services == null ? null : c.createArrayOf("text", services.toArray()));
                ps.setTimestamp(5, Timestamp.from(now));
                try (var rs = ps.executeQuery()) {
                    rs.next();
                    java.sql.Array a = rs.getArray(1);
                    return a == null ? List.<String>of() : List.of((String[]) a.getArray());
                }
            }
        });
    }

    @Override
    public Optional<String> updateSubscription(String tenantId, String planId, String status, Long fee, String cycle, Instant now) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("select platform.cp_update_subscription(?, ?, ?, ?, ?, ?::timestamptz)", String.class, tenantId, planId, status, fee, cycle, Timestamp.from(now)));
        } catch (DataIntegrityViolationException e) {
            throw new UnknownReferenceException("unknown reference");
        } catch (DataAccessException e) {
            if (String.valueOf(e.getMessage()).contains("tenant is deprovisioned")) throw new DeprovisionedException("deprovisioned");
            throw e;
        }
    }

    @Override
    public Metrics metrics() {
        return jdbc.queryForObject("select total_tenants, active_tenants, trial_tenants, past_due_tenants, total_beds, total_mrr_xaf from platform.cp_metrics()",
                (rs, i) -> new Metrics(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getBigDecimal(6).longValueExact()));
    }

    @Override
    public boolean startImpersonation(String sessionId, String tenantId, String reason, Instant started, Instant expires) {
        Boolean ok = jdbc.queryForObject("select platform.cp_start_impersonation(?::uuid, ?, ?, ?::timestamptz, ?::timestamptz)", Boolean.class, sessionId, tenantId, reason,
                Timestamp.from(started), Timestamp.from(expires));
        return Boolean.TRUE.equals(ok);
    }

    @Override
    public Optional<Session> session(String sessionId) {
        return jdbc.query("select session_id, admin_actor, target_tenant_id, reason, started_at, expires_at, ended_at from platform.cp_get_impersonation(?::uuid)",
                (rs, i) -> new Session(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), instant(rs, "started_at"), instant(rs, "expires_at"), instant(rs, "ended_at")), sessionId)
                .stream().findFirst();
    }

    @Override
    public boolean endImpersonation(String sessionId, Instant at) {
        Integer n = jdbc.queryForObject("select platform.cp_end_impersonation(?::uuid, ?::timestamptz)", Integer.class, sessionId, Timestamp.from(at));
        return n != null && n > 0;
    }

    // ---- pricing, entitlements, trial (V1791) -------------------------------------------------------------------------------------
    @Override
    public PricingRow pricing() {
        return jdbc.queryForObject("select min_fee, max_fee, quarterly_pct, annual_pct, trial_months, updated_at, updated_by from platform.cp_get_pricing()",
                (rs, i) -> new PricingRow(new Pricing.Settings(nl(rs, 1), nl(rs, 2), (Integer) intOrNull(rs, 3), intOrNull(rs, 4), intOrNull(rs, 5)), instant(rs, "updated_at"), rs.getString(7)));
    }

    private static Long nl(java.sql.ResultSet rs, int i) throws java.sql.SQLException { long v = rs.getLong(i); return rs.wasNull() ? null : v; }

    private static Integer intOrNull(java.sql.ResultSet rs, int i) throws java.sql.SQLException { int v = rs.getInt(i); return rs.wasNull() ? null : v; }

    @Override
    public void setPricing(Pricing.Settings s) {
        jdbc.queryForObject("select platform.cp_set_pricing(?::bigint, ?::bigint, ?::int, ?::int, ?::int)", Integer.class, s.minMonthlyFeeXaf(), s.maxMonthlyFeeXaf(), s.quarterlyDiscountPct(), s.annualDiscountPct(), s.trialMonths());
    }

    // ---- platform billing terms (V36830) ------------------------------------------------------------------------------------------
    @Override
    public Optional<BillingTerms> billingTerms(String tenantId) {
        return jdbc.query("select contract_reference, grace_days, after_grace_action, overdue_since, version, updated_at, updated_by from platform.cp_get_billing_terms(?)",
                (rs, i) -> new BillingTerms(tenantId, rs.getString(1), intOrNull(rs, 2), rs.getString(3), instant(rs, "overdue_since"), rs.getLong(5), instant(rs, "updated_at"), rs.getString(7)), tenantId).stream().findFirst();
    }

    @Override
    public long setBillingTerms(String tenantId, String contractReference, Integer graceDays, String afterGraceAction, long expectedVersion, String reason, Instant now) {
        Long v = jdbc.queryForObject("select platform.cp_set_billing_terms(?, ?, ?::int, ?, ?, ?, ?)", Long.class, tenantId, contractReference, graceDays, afterGraceAction, expectedVersion, reason, Timestamp.from(now));
        return v == null ? -1 : v;
    }

    @Override
    public long setBillingOverdue(String tenantId, Instant overdueSince, String reason, Instant now) {
        Long v = jdbc.queryForObject("select platform.cp_set_billing_overdue(?, ?::timestamptz, ?, ?)", Long.class, tenantId, overdueSince == null ? null : Timestamp.from(overdueSince), reason, Timestamp.from(now));
        return v == null ? -1 : v;
    }

    // ---- statutory parameter sets (V34600) ----------------------------------------------------------------------------------------
    @Override
    public List<StatutorySet> statutorySets(String code) {
        return jdbc.query("select set_id, code, effective_from, status, params, source_note, created_at, created_by from platform.cp_list_statutory_sets(?)",
                (rs, i) -> new StatutorySet(rs.getLong(1), rs.getString(2), rs.getDate(3).toString(), rs.getString(4), rs.getString(5), rs.getString(6), instant(rs, "created_at"), rs.getString(8)), code);
    }

    @Override
    public long addStatutorySet(String code, java.time.LocalDate effectiveFrom, String paramsJson, String status, String sourceNote) {
        try {
            Long id = jdbc.queryForObject("select platform.cp_add_statutory_set(?, ?, ?, ?, ?)", Long.class, code, java.sql.Date.valueOf(effectiveFrom), paramsJson, status, sourceNote);
            return id == null ? 0 : id;
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new DuplicateException("a parameter set with this code and effective date already exists");
        }
    }

    @Override
    public List<PlanDetail> planDetails() {
        return jdbc.query("select plan_id, display_name, monthly_fee_xaf, max_beds, max_active_staff_users, max_facilities, api_modules from platform.cp_list_plan_details()",
                (rs, i) -> new PlanDetail(rs.getString("plan_id"), rs.getString("display_name"), rs.getObject("monthly_fee_xaf") == null ? null : rs.getLong("monthly_fee_xaf"),
                        rs.getObject("max_beds") == null ? null : rs.getInt("max_beds"), rs.getObject("max_active_staff_users") == null ? null : rs.getInt("max_active_staff_users"),
                        rs.getObject("max_facilities") == null ? null : rs.getInt("max_facilities"), list(rs, "api_modules")));
    }

    @Override
    public boolean setEntitlements(String planId, Pricing.Entitlements e) {
        Integer n = jdbc.execute((java.sql.Connection c) -> {
            try (var ps = c.prepareStatement("select platform.cp_set_plan_entitlements(?, ?, ?, ?, ?)")) {
                ps.setString(1, planId);
                ps.setObject(2, e.maxBeds());
                ps.setObject(3, e.maxActiveStaffUsers());
                ps.setObject(4, e.maxFacilities());
                ps.setArray(5, c.createArrayOf("text", e.apiModules().toArray()));
                try (var rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
            }
        });
        return n != null && n > 0;
    }

    @Override
    public boolean setTrial(String tenantId, Instant start, Instant end) {
        Integer n = jdbc.queryForObject("select platform.cp_set_trial(?, ?::timestamptz, ?::timestamptz)", Integer.class, tenantId, Timestamp.from(start), Timestamp.from(end));
        return n != null && n > 0;
    }

    @Override
    public Optional<TrialRow> trial(String tenantId) {
        return jdbc.query("select status, trial_started_at, trial_ends_at from platform.cp_get_trial(?)", (rs, i) -> new TrialRow(rs.getString(1), instant(rs, "trial_started_at"), instant(rs, "trial_ends_at")), tenantId)
                .stream().findFirst();
    }

    @Override
    public void enableFlags(String tenantId, List<String> modules) {
        for (String m : modules) jdbc.query("select * from platform.cp_set_tenant_flag(?, ?, true)", rs -> { }, tenantId, m);
    }

    @Override
    public List<UsageRow> usage(String tenantId, Instant fromInclusive, Instant toExclusive) {
        return jdbc.query("select month, source, module, n from platform.cp_tenant_usage(?, ?::timestamptz, ?::timestamptz)",
                (rs, i) -> new UsageRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4)), tenantId, Timestamp.from(fromInclusive), Timestamp.from(toExclusive));
    }

    @Override
    public HealthRow health(String tenantId) {
        Instant[] sync = new Instant[1], oldest = new Instant[1];
        long[] unpublished = new long[1];
        List<ChainCheckRow> chains = jdbc.query("select * from platform.cp_tenant_health(?)", (rs, i) -> {
            sync[0] = instant(rs, "last_sync_push_at");
            oldest[0] = instant(rs, "outbox_oldest_unpublished_at");
            unpublished[0] = rs.getLong("outbox_unpublished");
            return new ChainCheckRow(rs.getString("chain"), rs.getString("outcome"), (Boolean) rs.getObject("intact"),
                    rs.getObject("entries_checked") == null ? null : rs.getLong("entries_checked"),
                    rs.getObject("first_broken_seq") == null ? null : rs.getLong("first_broken_seq"), instant(rs, "verified_at"));
        }, tenantId);
        return new HealthRow(sync[0], unpublished[0], oldest[0], chains);
    }

    @Override
    public List<com.opeshealth.control_plane.domain.ControlPlane.MasterRecordCount> masterRecordCounts(String tenantId, String facilityId) {
        return jdbc.query("select tenant_id, facility_id, kind, n from platform.cp_master_record_counts(?, ?)",
                (rs, i) -> new com.opeshealth.control_plane.domain.ControlPlane.MasterRecordCount(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4)), tenantId, facilityId);
    }
}
