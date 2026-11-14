package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.CashRepository;
import com.opeshealth.revenue_cycle.domain.Cash.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;

public class JdbcCashRepository implements CashRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public JdbcCashRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static java.sql.Date d(java.time.LocalDate x) { return java.sql.Date.valueOf(x); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String col, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(col).append(", id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by ").append(col).append(" desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public long nextSequence(String t, String scope, String name, int year, long start) {
        Long used = jdbc.queryForObject("insert into revenue_cycle.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,?,?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = revenue_cycle.sequence_counter.next_value + 1 returning next_value - 1", Long.class, t, scope, name, year, start + 1);
        return used;
    }

    // ---- conventions -----------------------------------------------------------------------------------------------------
    private static final String CONV = "id, convention_code, payer_name, payer_type, negotiated_discount_pct, default_co_pay_pct, annual_ceiling_per_beneficiary_xaf, claim_submission_channel, payment_terms_days, valid_from, valid_until, status, contact_person, contact_phone, created_by_actor, created_at, version";
    private static Convention conv(ResultSet rs, int n) throws SQLException {
        return new Convention(rs.getString("id"), rs.getString("convention_code"), rs.getString("payer_name"), PayerType.fromDb(rs.getString("payer_type")), rs.getInt("negotiated_discount_pct"), rs.getInt("default_co_pay_pct"),
                rs.getLong("annual_ceiling_per_beneficiary_xaf"), Channel.fromDb(rs.getString("claim_submission_channel")), rs.getInt("payment_terms_days"), rs.getDate("valid_from").toLocalDate(), rs.getDate("valid_until").toLocalDate(),
                ConventionStatus.fromDb(rs.getString("status")), rs.getString("contact_person"), rs.getString("contact_phone"), rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insertConvention(String t, Convention c) {
        jdbc.update("insert into revenue_cycle.payer_convention (tenant_id, id, convention_code, payer_name, payer_type, negotiated_discount_pct, default_co_pay_pct, annual_ceiling_per_beneficiary_xaf, claim_submission_channel, payment_terms_days, valid_from, valid_until, status, contact_person, contact_phone, created_by_actor, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, c.id(), c.code(), c.payerName(), c.payerType().db(), c.negotiatedDiscountPct(), c.defaultCoPayPct(), c.annualCeilingPerBeneficiaryXaf(), c.channel().db(), c.paymentTermsDays(), d(c.validFrom()), d(c.validUntil()),
                c.status().db(), c.contactPerson(), c.contactPhone(), c.createdByActor(), ts(c.createdAt()), c.version());
    }

    @Override
    public Optional<Convention> findConvention(String t, String id) {
        return jdbc.query("select " + CONV + " from revenue_cycle.payer_convention where tenant_id = ? and id = ?", JdbcCashRepository::conv, t, id).stream().findFirst();
    }

    @Override
    public Page<Convention> conventions(String t, ConventionStatus status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + CONV + " from revenue_cycle.payer_convention where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        return page(sql, args, "created_at", cursor, limit, JdbcCashRepository::conv, Convention::id, Convention::createdAt);
    }

    // ---- letters ---------------------------------------------------------------------------------------------------------
    private static final String PEC = "id, facility_id, pec_number, patient_id, patient_name, convention_id, payer_name, coverage_pct, ceiling_amount_xaf, consumed_amount_xaf, covered_services::text as covered_services, issued_at, expires_at, authorized_by_actor, diagnosis_code, status, notes, version, created_at";

    private Letter letter(ResultSet rs, int n) throws SQLException {
        List<String> names = mapper.readValue(rs.getString("covered_services"), mapper.getTypeFactory().constructCollectionType(List.class, String.class));
        return new Letter(rs.getString("id"), rs.getString("facility_id"), rs.getString("pec_number"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("convention_id"), rs.getString("payer_name"),
                rs.getInt("coverage_pct"), rs.getLong("ceiling_amount_xaf"), rs.getLong("consumed_amount_xaf"), names.stream().map(Service::fromDb).toList(), rs.getDate("issued_at").toLocalDate(), rs.getDate("expires_at").toLocalDate(),
                rs.getString("authorized_by_actor"), rs.getString("diagnosis_code"), LetterStatus.fromDb(rs.getString("status")), rs.getString("notes"), rs.getLong("version"));
    }

    @Override
    public void insertLetter(String t, Letter l) {
        jdbc.update("insert into revenue_cycle.letter_of_guarantee (tenant_id, id, facility_id, pec_number, patient_id, patient_name, convention_id, payer_name, coverage_pct, ceiling_amount_xaf, consumed_amount_xaf, covered_services, issued_at, expires_at, authorized_by_actor, diagnosis_code, status, notes, version) values (?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?)",
                t, l.id(), l.facilityId(), l.pecNumber(), l.patientId(), l.patientName(), l.conventionId(), l.payerName(), l.coveragePct(), l.ceilingAmountXaf(), l.consumedAmountXaf(),
                mapper.writeValueAsString(l.coveredServices().stream().map(Service::db).toList()), d(l.issuedAt()), d(l.expiresAt()), l.authorizedByActor(), l.diagnosisCode(), l.status().db(), l.notes(), l.version());
    }

    @Override
    public Optional<Letter> findLetter(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + PEC + " from revenue_cycle.letter_of_guarantee where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), this::letter, t, id).stream().findFirst();
    }

    @Override
    public boolean saveLetter(String t, Letter before, Letter a) {
        return jdbc.update("update revenue_cycle.letter_of_guarantee set consumed_amount_xaf = ?, status = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.consumedAmountXaf(), a.status().db(), t, a.id(), before.version()) > 0;
    }

    @Override
    public void insertConsumption(String t, String pecId, String facilityId, long amountXaf, String reference, String actor, Instant at) {
        jdbc.update("insert into revenue_cycle.pec_consumption (tenant_id, pec_id, facility_id, amount_xaf, reference, consumed_by_actor, consumed_at) values (?,?,?,?,?,?,?)", t, pecId, facilityId, amountXaf, reference, actor, ts(at));
    }

    @Override
    public Page<Letter> letters(String t, String patientId, LetterStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + PEC + " from revenue_cycle.letter_of_guarantee where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return page(sql, args, "created_at", cursor, limit, this::letter, Letter::id, l -> jdbc.queryForObject("select created_at from revenue_cycle.letter_of_guarantee where tenant_id = ? and id = ?", Timestamp.class, t, l.id()).toInstant());
    }

    // ---- shifts ----------------------------------------------------------------------------------------------------------
    private static final String SH = "id, facility_id, shift_code, cashier_actor, cashier_name, desk_name, opened_at, closed_at, status, opening_float_xaf, cash_collected_xaf, mtn_momo_collected_xaf, orange_money_collected_xaf, insurance_pec_vouchers_xaf, refunds_disbursed_xaf, counted_physical_cash_xaf, variance_xaf, supervisor_sign_off, notes, version";

    private static Shift shift(ResultSet rs, int n) throws SQLException {
        long counted = rs.getLong("counted_physical_cash_xaf");
        Long c = rs.wasNull() ? null : counted;
        long variance = rs.getLong("variance_xaf");
        Long v = rs.wasNull() ? null : variance;
        return new Shift(rs.getString("id"), rs.getString("facility_id"), rs.getString("shift_code"), rs.getString("cashier_actor"), rs.getString("cashier_name"), rs.getString("desk_name"), rs.getTimestamp("opened_at").toInstant(),
                inst(rs.getTimestamp("closed_at")), ShiftStatus.fromDb(rs.getString("status")), rs.getLong("opening_float_xaf"), rs.getLong("cash_collected_xaf"), rs.getLong("mtn_momo_collected_xaf"), rs.getLong("orange_money_collected_xaf"),
                rs.getLong("insurance_pec_vouchers_xaf"), rs.getLong("refunds_disbursed_xaf"), c, v, rs.getString("supervisor_sign_off"), rs.getString("notes"), rs.getLong("version"));
    }

    @Override
    public void insertShift(String t, Shift s) {
        jdbc.update("insert into revenue_cycle.cashier_shift (tenant_id, id, facility_id, shift_code, cashier_actor, cashier_name, desk_name, opened_at, status, opening_float_xaf, expected_closing_cash_xaf, notes, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, s.id(), s.facilityId(), s.shiftCode(), s.cashierActor(), s.cashierName(), s.deskName(), ts(s.openedAt()), s.status().db(), s.openingFloatXaf(), s.expectedClosingCashXaf(), s.notes(), s.version());
    }

    @Override
    public Optional<Shift> findShift(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + SH + " from revenue_cycle.cashier_shift where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcCashRepository::shift, t, id).stream().findFirst();
    }

    @Override
    public Optional<Shift> findOpenShiftOf(String t, String actor, boolean forUpdate) {
        return jdbc.query("select " + SH + " from revenue_cycle.cashier_shift where tenant_id = ? and cashier_actor = ? and status = 'open'" + (forUpdate ? " for update" : ""), JdbcCashRepository::shift, t, actor).stream().findFirst();
    }

    @Override
    public boolean saveShift(String t, Shift before, Shift a) {
        return jdbc.update("update revenue_cycle.cashier_shift set status = ?, closed_at = ?, cash_collected_xaf = ?, mtn_momo_collected_xaf = ?, orange_money_collected_xaf = ?, insurance_pec_vouchers_xaf = ?, refunds_disbursed_xaf = ?, "
                        + "expected_closing_cash_xaf = ?, counted_physical_cash_xaf = ?, variance_xaf = ?, supervisor_sign_off = ?, notes = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status().db(), ts(a.closedAt()), a.cashCollectedXaf(), a.mtnMomoCollectedXaf(), a.orangeMoneyCollectedXaf(), a.insurancePecVouchersXaf(), a.refundsDisbursedXaf(), a.expectedClosingCashXaf(), a.countedPhysicalCashXaf(),
                a.varianceXaf(), a.supervisorSignOff(), a.notes(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Shift> shifts(String t, ShiftStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SH + " from revenue_cycle.cashier_shift where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return page(sql, args, "opened_at", cursor, limit, JdbcCashRepository::shift, Shift::id, Shift::openedAt);
    }

    @Override
    public void ensureSequenceAtLeast(String t, String scope, String name, int year, long nextValue) {
        jdbc.update("insert into revenue_cycle.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,?,?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = greatest(revenue_cycle.sequence_counter.next_value, excluded.next_value)", t, scope == null ? "" : scope, name, year, nextValue);
    }

    @Override
    public boolean conventionCodeTaken(String t, String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.payer_convention where tenant_id = ? and convention_code = ?)", Boolean.class, t, code));
    }

    @Override
    public boolean pecNumberTaken(String t, String number) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.letter_of_guarantee where tenant_id = ? and pec_number = ?)", Boolean.class, t, number));
    }

    @Override
    public boolean shiftCodeTaken(String t, String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.cashier_shift where tenant_id = ? and shift_code = ?)", Boolean.class, t, code));
    }

    @Override
    public void insertClosedShift(String t, Shift s) {
        jdbc.update("insert into revenue_cycle.cashier_shift (tenant_id, id, facility_id, shift_code, cashier_actor, cashier_name, desk_name, opened_at, closed_at, status, opening_float_xaf, cash_collected_xaf, mtn_momo_collected_xaf, "
                        + "orange_money_collected_xaf, insurance_pec_vouchers_xaf, refunds_disbursed_xaf, expected_closing_cash_xaf, counted_physical_cash_xaf, variance_xaf, supervisor_sign_off, notes, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, s.id(), s.facilityId(), s.shiftCode(), s.cashierActor(), s.cashierName(), s.deskName(), ts(s.openedAt()), ts(s.closedAt()), s.status().db(), s.openingFloatXaf(), s.cashCollectedXaf(), s.mtnMomoCollectedXaf(),
                s.orangeMoneyCollectedXaf(), s.insurancePecVouchersXaf(), s.refundsDisbursedXaf(), s.expectedClosingCashXaf(), s.countedPhysicalCashXaf(), s.varianceXaf(), s.supervisorSignOff(), s.notes(), s.version());
    }

    @Override
    public List<Long> consumptionsOf(String t, String pecId) {
        return jdbc.queryForList("select amount_xaf from revenue_cycle.pec_consumption where tenant_id = ? and pec_id = ? order by id", Long.class, t, pecId);
    }
}
