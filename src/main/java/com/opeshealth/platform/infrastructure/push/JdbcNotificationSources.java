package com.opeshealth.platform.infrastructure.push;

import com.opeshealth.platform.application.push.NotificationSources;
import com.opeshealth.platform.application.push.StaffNotificationProducer;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Read model behind the staff notification producer: the platform outbox (platform-owned) plus read-only lookups of the records the events name, the referral
 * event log and the eMAR schedule (cross-schema, like analytics_ai's population read model). Runs inside the producer's tenant transaction (forced RLS); the
 * tenant is in every predicate. Staff directory = active membership at the facility ('*' = all) whose latest assignment event for the role is a grant.
 * Wards have no staff assignment in the platform yet, so "ward nurses" are the nurses of the patient's facility.
 */
public class JdbcNotificationSources implements NotificationSources, StaffNotificationProducer.Cursors {
    static final Set<String> NURSE = Set.of("triage_nurse", "ward_nurse");   // feat/rbac-tightening: + ward_nurse (eMAR doses and critical results on the ward)
    static final Set<String> CLINICIAN = Set.of("clinician");
    static final Set<String> SUPERVISOR = Set.of("admin");
    static final Set<String> APPROVERS = Set.of("admin", "accountant");
    static final Set<String> HR = Set.of("admin", "hr_payroll");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcNotificationSources(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // ---- cursors ---------------------------------------------------------------------------------------------------------------
    @Override
    public Optional<Position> get(String t, String source) {
        return jdbc.query("select last_at, last_id from platform.staff_notification_cursor where tenant_id = ? and source = ?",
                (rs, n) -> new Position(rs.getTimestamp(1).toInstant(), rs.getString(2)), t, source).stream().findFirst();
    }

    @Override
    public void save(String t, String source, Position p, Instant now) {
        jdbc.update("insert into platform.staff_notification_cursor (tenant_id, source, last_at, last_id, updated_at) values (?,?,?,?,?) "
                + "on conflict (tenant_id, source) do update set last_at = excluded.last_at, last_id = excluded.last_id, updated_at = excluded.updated_at",
                t, source, Timestamp.from(p.at()), p.id(), Timestamp.from(now));
    }

    // ---- directory -------------------------------------------------------------------------------------------------------------
    List<String> staff(String t, Set<String> roles, String facilityId) {
        StringBuilder sql = new StringBuilder("select m.subject_id from platform.user_memberships m where m.tenant_id = ? and m.status = 'active'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (facilityId != null) { sql.append(" and (? = any(m.facility_ids) or '*' = any(m.facility_ids))"); args.add(facilityId); }
        sql.append(" and exists (select 1 from (select distinct on (e.role_key) e.action from platform.role_assignment_events e where e.tenant_id = m.tenant_id and e.subject_id = m.subject_id"
                + " and e.role_key in (").append(String.join(",", Collections.nCopies(roles.size(), "?"))).append(") order by e.role_key, e.seq desc) x where x.action = 'grant')");
        args.addAll(roles);
        sql.append(" order by m.subject_id limit 200");
        return jdbc.queryForList(sql.toString(), String.class, args.toArray());
    }

    private static List<String> union(List<String> a, List<String> b) {
        Set<String> s = new LinkedHashSet<>(a); s.addAll(b); return List.copyOf(s);
    }

    // ---- sources ---------------------------------------------------------------------------------------------------------------
    @Override
    public List<Item> after(String t, String source, Instant afterAt, String afterId, int limit, Instant now) {
        return switch (source) {
            case "lab_result" -> outbox(t, List.of("diagnostics.lab_result.released", "diagnostics.lab_result.recorded"), afterAt, afterId, limit, this::labResult);
            case "imaging_result" -> outbox(t, List.of("diagnostics.radiology_study.completed"), afterAt, afterId, limit, this::imaging);
            case "inbox_task" -> outbox(t, List.of("outpatient_clinical.clinician_inbox_task.created"), afterAt, afterId, limit, this::inboxTask);
            case "payroll" -> outbox(t, List.of("workforce.payslip.submitted"), afterAt, afterId, limit, this::payroll);
            case "referral" -> referrals(t, afterAt, afterId, limit);
            case "emar_overdue" -> emarOverdue(t, afterAt, afterId, limit, now);
            case "emar_offline_review" -> emarOfflineReview(t, afterAt, afterId, limit);
            case "license_expiry" -> licenseExpiry(t, afterAt, afterId, limit, now);
            case "audit_chain" -> auditChain(t, afterAt, afterId, limit);
            case "early_warning" -> outbox(t, List.of("outpatient_clinical.news2.escalation_required"), afterAt, afterId, limit, this::news2Escalation);
            case "shift_roster" -> outbox(t, List.of("workforce.shift.scheduled", "workforce.shift.absent"), afterAt, afterId, limit, this::shiftRoster);
            case "shift_swap" -> outbox(t, List.of("workforce.shift_swap.requested", "workforce.shift_swap.accepted", "workforce.shift_swap.declined", "workforce.shift_swap.approved",
                    "workforce.shift_swap.rejected"), afterAt, afterId, limit, this::shiftSwap);
            case "time_off" -> outbox(t, List.of("workforce.time_off.requested", "workforce.time_off.approved", "workforce.time_off.rejected"), afterAt, afterId, limit, this::timeOff);
            case "shift_reminder" -> shiftReminder(t, afterAt, afterId, limit, now);
            case "clock_in_reminder" -> clockInReminder(t, afterAt, afterId, limit, now);
            case "break_glass" -> outbox(t, List.of("platform.break_glass.started"), afterAt, afterId, limit, this::breakGlass);
            default -> List.of();
        };
    }

    /** A scheduled audit-chain verification that found the chain BROKEN (or could not run) alerts the tenant's admins (ids only). */
    private List<Item> auditChain(String t, Instant afterAt, String afterId, int limit) {
        StringBuilder sql = new StringBuilder("select verification_id::text, verified_at, chain, outcome from platform.audit_chain_verifications where tenant_id = ? and outcome in ('broken', 'error')");
        List<Object> args = new ArrayList<>(List.of(t));
        if (afterAt != null) { sql.append(" and (verified_at, verification_id::text) > (?, ?)"); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by verified_at, verification_id::text limit ?");
        args.add(limit);
        record Row(String id, Instant at, String chain, String outcome) {}
        List<Row> rows = jdbc.query(sql.toString(), (rs, n) -> new Row(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4)), args.toArray());
        List<Item> out = new ArrayList<>();
        for (Row r : rows)
            out.add(new Item(r.at(), r.id(), List.of(new Signal("audit_chain:" + r.id(), "system", "audit.chain_broken", "audit_chain_verification", r.id(), null, staff(t, SUPERVISOR, null)))));
        return out;
    }

    record Ev(String eventId, String facilityId, String aggregateId, String payload, Instant at) {}
    interface Mapper { List<NotificationSources.Signal> map(String tenantId, Ev e); }

    private List<Item> outbox(String t, List<String> types, Instant afterAt, String afterId, int limit, Mapper m) {
        StringBuilder sql = new StringBuilder("select event_id::text, facility_id, aggregate_id, payload::text, occurred_at from platform.outbox_events where tenant_id = ? and event_type in (")
                .append(String.join(",", Collections.nCopies(types.size(), "?"))).append(")");
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(types);
        if (afterAt != null) { sql.append(" and (occurred_at, event_id::text) > (?, ?)"); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by occurred_at, event_id::text limit ?");
        args.add(limit);
        List<Ev> evs = jdbc.query(sql.toString(), (rs, n) -> new Ev(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), args.toArray());
        List<Item> out = new ArrayList<>();
        for (Ev e : evs) out.add(new Item(e.at(), e.eventId(), m.map(t, e)));
        return out;
    }

    private List<NotificationSources.Signal> labResult(String t, Ev e) {
        record Lab(String id, String facilityId, String patientId, String orderer, boolean critical) {}
        var lab = jdbc.query("select id, facility_id, patient_id, requested_by_actor, has_critical from diagnostics.lab_order where tenant_id = ? and id = ?",
                (rs, n) -> new Lab(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)), t, e.aggregateId()).stream().findFirst();
        if (lab.isEmpty()) return List.of();
        Lab l = lab.get();
        if (!l.critical()) return List.of(new Signal("evt:" + e.eventId(), "result", "result.available", "lab_order", l.id(), l.facilityId(), List.of(l.orderer())));
        List<String> to = List.of(l.orderer());
        Long admitted = jdbc.queryForObject("select count(*) from inpatient_acute.admission where tenant_id = ? and patient_id = ? and status = 'admitted'", Long.class, t, l.patientId());
        if (admitted != null && admitted > 0 && l.facilityId() != null) to = union(to, staff(t, NURSE, l.facilityId()));
        return List.of(new Signal("evt:" + e.eventId(), "result", "result.critical_available", "lab_order", l.id(), l.facilityId(), to));
    }

    /** C-10: the responsible clinician of a NEWS2 escalation. Generic key only; the score and patient stay in the record. */
    private List<NotificationSources.Signal> news2Escalation(String t, Ev e) {
        record V(String id, String facilityId, String patientId, String recordedBy) {}
        var v = jdbc.query("select id, facility_id, patient_id, recorded_by from outpatient_clinical.triage_vitals where tenant_id = ? and id = ?",
                (rs, n) -> new V(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), t, e.aggregateId()).stream().findFirst();
        if (v.isEmpty()) return List.of();
        V x = v.get();
        List<String> to = jdbc.queryForList("select admitted_by_actor from inpatient_acute.admission where tenant_id = ? and patient_id = ? and status = 'admitted' order by admitted_by_actor limit 5",
                String.class, t, x.patientId());
        if (to.isEmpty() && x.facilityId() != null) to = staff(t, CLINICIAN, x.facilityId());
        List<String> recipients = to.stream().filter(r -> r != null && !r.equals(x.recordedBy())).distinct().toList();
        return recipients.isEmpty() ? List.of() : List.of(new Signal("evt:" + e.eventId(), "task", "news2.escalation_required", "triage_vitals", x.id(), x.facilityId(), recipients));
    }

    private List<NotificationSources.Signal> imaging(String t, Ev e) {
        return jdbc.query("select id, facility_id, ordered_by_actor from diagnostics.radiology_study where tenant_id = ? and id = ?",
                (rs, n) -> new Signal("evt:" + e.eventId(), "result", "imaging.result_available", "radiology_study", rs.getString(1), rs.getString(2), List.of(rs.getString(3))), t, e.aggregateId());
    }

    private List<NotificationSources.Signal> inboxTask(String t, Ev e) {
        return jdbc.query("select id, facility_id, assigned_clinician from outpatient_clinical.clinician_inbox_task where tenant_id = ? and id = ?",
                (rs, n) -> new Signal("evt:" + e.eventId(), "task", "task.assigned", "clinician_inbox_task", rs.getString(1), rs.getString(2), List.of(rs.getString(3))), t, e.aggregateId());
    }

    /** feat/rbac-tightening: an admin opened break-glass -> the facility's OTHER admins (never the actor). Generic key; who, which patient and why stay in the audit trail. */
    private List<NotificationSources.Signal> breakGlass(String t, Ev e) {
        String actor = null;
        try { Object a = JSON.readValue(e.payload(), Map.class).get("actor"); actor = a == null ? null : a.toString(); } catch (RuntimeException ignored) { }
        String self = actor;
        List<String> to = staff(t, SUPERVISOR, e.facilityId()).stream().filter(r -> !r.equals(self)).toList();
        return to.isEmpty() ? List.of() : List.of(new Signal("evt:" + e.eventId(), "system", "access.break_glass_opened", "break_glass_session", e.aggregateId(), e.facilityId(), to));
    }

    private List<NotificationSources.Signal> payroll(String t, Ev e) {
        String submitter = null;
        try { Object a = JSON.readValue(e.payload(), Map.class).get("actor"); submitter = a == null ? null : a.toString(); } catch (RuntimeException ignored) { }
        String s = submitter;
        List<String> to = staff(t, APPROVERS, null).stream().filter(r -> !r.equals(s)).toList();   // maker-checker: never the submitter
        return List.of(new Signal("evt:" + e.eventId(), "system", "payroll.submitted", "payslip", e.aggregateId(), null, to));
    }

    private List<Item> referrals(String t, Instant afterAt, String afterId, int limit) {
        StringBuilder sql = new StringBuilder("select e.id, e.occurred_at, r.id, r.target_facility_id from outpatient_clinical.referral_event e join outpatient_clinical.referral r"
                + " on r.tenant_id = e.tenant_id and r.id = e.referral_id where e.tenant_id = ? and e.event_type = 'requested'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (afterAt != null) { sql.append(" and (e.occurred_at, e.id) > (?, ?)"); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by e.occurred_at, e.id limit ?");
        args.add(limit);
        record Row(String id, Instant at, String referralId, String target) {}
        List<Row> rows = jdbc.query(sql.toString(), (rs, n) -> new Row(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4)), args.toArray());
        List<Item> out = new ArrayList<>();
        for (Row r : rows) {
            List<Signal> s = r.target() == null ? List.of()   // external recipient: nobody in this tenant to notify
                    : List.of(new Signal("referral:" + r.id(), "task", "referral.received", "referral", r.referralId(), r.target(), staff(t, CLINICIAN, r.target())));
            out.add(new Item(r.at(), r.id(), s));
        }
        return out;
    }

    private List<Item> emarOverdue(String t, Instant afterAt, String afterId, int limit, Instant now) {
        Optional<Integer> window = jdbc.queryForList("select window_minutes from orders_medication.emar_config where tenant_id = ?", Integer.class, t).stream().findFirst();
        if (window.isEmpty()) return List.of();   // the clinic defines "overdue"; nothing is invented
        Instant edge = now.minus(window.get(), ChronoUnit.MINUTES);
        StringBuilder sql = new StringBuilder("select id, scheduled_at, facility_id from orders_medication.emar_administration where tenant_id = ? and status = 'scheduled' and scheduled_at < ?");
        List<Object> args = new ArrayList<>(List.of(t, Timestamp.from(edge)));
        if (afterAt != null) { sql.append(" and (scheduled_at, id) > (?, ?)"); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by scheduled_at, id limit ?");
        args.add(limit);
        record Row(String id, Instant at, String facilityId) {}
        List<Row> rows = jdbc.query(sql.toString(), (rs, n) -> new Row(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3)), args.toArray());
        List<Item> out = new ArrayList<>();
        for (Row r : rows) {
            List<Signal> s = r.facilityId() == null ? List.of()
                    : List.of(new Signal("emar_overdue:" + r.id(), "medication", "medication.dose_overdue", "emar_administration", r.id(), r.facilityId(), staff(t, NURSE, r.facilityId())));
            out.add(new Item(r.at(), r.id(), s));
        }
        return out;
    }

    /** C-06: a refused offline eMAR write resolved on the device -> the facility's supervisors (admin; no charge-nurse role exists yet), never the reporter alone. */
    private List<Item> emarOfflineReview(String t, Instant afterAt, String afterId, int limit) {
        StringBuilder sql = new StringBuilder("select id, reported_at, facility_id from orders_medication.emar_offline_review where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (afterAt != null) { sql.append(" and (reported_at, id) > (?, ?)"); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by reported_at, id limit ?");
        args.add(limit);
        record Row(String id, Instant at, String facilityId) {}
        List<Row> rows = jdbc.query(sql.toString(), (rs, n) -> new Row(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3)), args.toArray());
        List<Item> out = new ArrayList<>();
        for (Row r : rows)
            out.add(new Item(r.at(), r.id(), List.of(new Signal("emar_offline_review:" + r.id(), "medication", "medication.offline_write_refused", "emar_offline_review", r.id(), r.facilityId(), staff(t, SUPERVISOR, r.facilityId())))));
        return out;
    }

    // ---- staff self-service on the roster (workforce V60590): reach staff whether or not they are on shift ------------------------------------
    static final Set<String> ROSTER_APPROVERS = Set.of("admin", "hr_payroll");

    /** The login subject of a roster user id (the linked subject when the id is an employee id). */
    private String subject(String t, String userId) {
        if (userId == null) return null;
        return jdbc.queryForList("select subject_id from workforce.employee_login_link where tenant_id = ? and employee_id = ?", String.class, t, userId).stream().findFirst().orElse(userId);
    }

    private static String payloadField(String payload, String field) {
        try { Object a = JSON.readValue(payload, Map.class).get(field); return a == null ? null : a.toString(); } catch (RuntimeException e) { return null; }
    }

    private List<NotificationSources.Signal> shiftRoster(String t, Ev e) {
        if (payloadField(e.payload(), "swapRequestId") != null) return List.of();   // a swap/cover result: the swap source already tells both people
        record S(String id, String facilityId, String userId) {}
        var s = jdbc.query("select id, facility_id, user_id from workforce.shift where tenant_id = ? and id = ?", (rs, n) -> new S(rs.getString(1), rs.getString(2), rs.getString(3)), t, e.aggregateId()).stream().findFirst();
        if (s.isEmpty()) return List.of();
        String key = e.payload() != null && e.payload().contains("shiftId") && isAbsent(t, s.get().id()) ? "shift.cancelled" : "shift.assigned";
        return List.of(new Signal("evt:" + e.eventId(), "system", key, "shift", s.get().id(), s.get().facilityId(), List.of(subject(t, s.get().userId()))));
    }

    private boolean isAbsent(String t, String id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.shift where tenant_id = ? and id = ? and status = 'absent')", Boolean.class, t, id));
    }

    private List<NotificationSources.Signal> shiftSwap(String t, Ev e) {
        record R(String id, String facilityId, String status, String requester, String requesterUser, String targetUser) {}
        var r = jdbc.query("select id, facility_id, status, requested_by_actor, requester_user_id, target_user_id from workforce.shift_swap_request where tenant_id = ? and id = ?",
                (rs, n) -> new R(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), t, e.aggregateId()).stream().findFirst();
        if (r.isEmpty()) return List.of();
        R x = r.get();
        String requester = x.requester(), target = subject(t, x.targetUser());
        String actor = payloadField(e.payload(), "actor");
        List<String> to; String key;
        switch (e.payload() == null ? "" : eventSuffix(t, e)) {
            case "requested" -> { to = List.of(target); key = "shift.swap_requested"; }
            case "accepted" -> {
                to = union(List.of(requester), staff(t, ROSTER_APPROVERS, x.facilityId()).stream().filter(s -> !s.equals(requester) && !s.equals(target)).toList());   // maker-checker: approvers are never a party
                key = "shift.swap_accepted";
            }
            case "declined" -> { to = List.of(requester); key = "shift.swap_declined"; }
            case "approved" -> { to = List.of(requester, target); key = "shift.swap_approved"; }
            case "rejected" -> { to = List.of(requester, target); key = "shift.swap_rejected"; }
            default -> { return List.of(); }
        }
        List<String> recipients = to.stream().filter(s -> s != null && !s.equals(actor)).distinct().toList();
        return recipients.isEmpty() ? List.of() : List.of(new Signal("evt:" + e.eventId(), "task", key, "shift_swap_request", x.id(), x.facilityId(), recipients));
    }

    private String eventSuffix(String t, Ev e) {
        return jdbc.queryForList("select event_type from platform.outbox_events where tenant_id = ? and event_id::text = ?", String.class, t, e.eventId()).stream().findFirst()
                .map(s -> s.substring(s.lastIndexOf('.') + 1)).orElse("");
    }

    private List<NotificationSources.Signal> timeOff(String t, Ev e) {
        var r = jdbc.queryForList("select requested_by_actor from workforce.time_off_request where tenant_id = ? and id = ?", String.class, t, e.aggregateId()).stream().findFirst();
        if (r.isEmpty()) return List.of();
        String requester = r.get();
        String what = eventSuffix(t, e);
        if (what.equals("requested")) {
            List<String> to = staff(t, ROSTER_APPROVERS, null).stream().filter(s -> !s.equals(requester)).toList();
            return to.isEmpty() ? List.of() : List.of(new Signal("evt:" + e.eventId(), "task", "time_off.requested", "time_off_request", e.aggregateId(), null, to));
        }
        return List.of(new Signal("evt:" + e.eventId(), "system", "time_off." + what, "time_off_request", e.aggregateId(), null, List.of(requester)));
    }

    /** Upcoming-shift reminder: only when the tenant set a lead time (nothing invented); one per shift. */
    private List<Item> shiftReminder(String t, Instant afterAt, String afterId, int limit, Instant now) {
        Optional<Integer> lead = jdbc.queryForList("select reminder_lead_minutes from workforce.shift_self_service_config where tenant_id = ? and reminder_lead_minutes is not null", Integer.class, t).stream().findFirst();
        if (lead.isEmpty()) return List.of();
        StringBuilder sql = new StringBuilder("select id, start_time, facility_id, user_id from workforce.shift where tenant_id = ? and status = 'scheduled' and start_time > ? and start_time <= ?");
        List<Object> args = new ArrayList<>(List.of(t, Timestamp.from(now), Timestamp.from(now.plus(lead.get(), ChronoUnit.MINUTES))));
        if (afterAt != null) { sql.append(" and (start_time, id) > (?, ?)"); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by start_time, id limit ?");
        args.add(limit);
        return shiftItems(t, sql.toString(), args, "shift_reminder:", "shift.reminder");
    }

    /** At shift start, a person who has not clocked in (only when the tenant enabled clock in / out). */
    private List<Item> clockInReminder(String t, Instant afterAt, String afterId, int limit, Instant now) {
        Boolean on = jdbc.queryForList("select clock_enabled from workforce.shift_self_service_config where tenant_id = ?", Boolean.class, t).stream().findFirst().orElse(false);
        if (!Boolean.TRUE.equals(on)) return List.of();
        StringBuilder sql = new StringBuilder("select s.id, s.start_time, s.facility_id, s.user_id from workforce.shift s where s.tenant_id = ? and s.status = 'scheduled' and s.start_time <= ? and s.end_time > ?"
                + " and not exists (select 1 from workforce.shift_attendance a where a.tenant_id = s.tenant_id and a.shift_id = s.id)");
        List<Object> args = new ArrayList<>(List.of(t, Timestamp.from(now), Timestamp.from(now)));
        if (afterAt != null) { sql.append(" and (s.start_time, s.id) > (?, ?)"); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by s.start_time, s.id limit ?");
        args.add(limit);
        return shiftItems(t, sql.toString(), args, "clock_in_reminder:", "shift.clock_in_reminder");
    }

    private List<Item> shiftItems(String t, String sql, List<Object> args, String dedupe, String key) {
        record Row(String id, Instant at, String facilityId, String userId) {}
        List<Row> rows = jdbc.query(sql, (rs, n) -> new Row(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4)), args.toArray());
        List<Item> out = new ArrayList<>();
        for (Row r : rows) out.add(new Item(r.at(), r.id(), List.of(new Signal(dedupe + r.id(), "system", key, "shift", r.id(), r.facilityId(), List.of(subject(t, r.userId()))))));
        return out;
    }

    /**
     * Licence expiry reminders to HR (staff profile, V60581): a staff licence becomes due when today reaches (expiry - the clinic's reminder window). No window is bundled:
     * without workforce.staff_profile_settings nothing is sent. The dedupe key carries the expiry date, so a renewed licence reminds again before its new expiry.
     */
    private List<Item> licenseExpiry(String t, Instant afterAt, String afterId, int limit, Instant now) {
        Optional<Integer> days = jdbc.queryForList("select license_reminder_days from workforce.staff_profile_settings where tenant_id = ?", Integer.class, t).stream().findFirst();
        if (days.isEmpty()) return List.of();
        String due = "((license_expiry_date - ?::int)::timestamp at time zone 'UTC')";
        StringBuilder sql = new StringBuilder("select id, " + due + " as due_at, facility_id, license_expiry_date from workforce.staff_employee where tenant_id = ? and status <> 'offboarded' and license_expiry_date is not null and "
                + due + " <= ?");
        List<Object> args = new ArrayList<>(List.of(days.get(), t, days.get(), Timestamp.from(now)));
        if (afterAt != null) { sql.append(" and (" + due + ", id) > (?, ?)"); args.add(days.get()); args.add(Timestamp.from(afterAt)); args.add(afterId); }
        sql.append(" order by due_at, id limit ?");
        args.add(limit);
        record Row(String id, Instant at, String facilityId, String expiry) {}
        List<Row> rows = jdbc.query(sql.toString(), (rs, n) -> new Row(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4)), args.toArray());
        List<Item> out = new ArrayList<>();
        for (Row r : rows)
            out.add(new Item(r.at(), r.id(), List.of(new Signal("license:" + r.id() + ":" + r.expiry(), "system", "staff.license_expiring", "staff_employee", r.id(), r.facilityId(), staff(t, HR, r.facilityId())))));
        return out;
    }
}
