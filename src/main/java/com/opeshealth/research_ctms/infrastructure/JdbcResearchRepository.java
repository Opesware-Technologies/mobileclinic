package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.ResearchRepository;
import com.opeshealth.research_ctms.domain.DeidPipelines.*;
import com.opeshealth.research_ctms.domain.ExportJobs;
import com.opeshealth.research_ctms.domain.ExportJobs.Artefact;
import com.opeshealth.research_ctms.domain.ExportJobs.Job;
import com.opeshealth.research_ctms.domain.Licensing.*;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Category;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Entry;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Format;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Operation;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Validation;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class JdbcResearchRepository implements ResearchRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcResearchRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    private static String json(Object o) {
        try { return JSON.writeValueAsString(o); } catch (RuntimeException e) { throw new IllegalStateException(e); }
    }

    private static JsonNode tree(String s) {
        try { return JSON.readTree(s); } catch (RuntimeException e) { throw new IllegalStateException(e); }
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String col, String idCol, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(col).append(", ").append(idCol).append(") < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by ").append(col).append(" desc, ").append(idCol).append(" desc limit ?");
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
    public long nextSequence(String t, String name, String scope, long start) {
        jdbc.update("insert into research_ctms.sequence_counter (tenant_id, name, scope, next_value) values (?,?,?,?) on conflict (tenant_id, name, scope) do nothing", t, name, scope, start);
        return jdbc.queryForObject("update research_ctms.sequence_counter set next_value = next_value + 1 where tenant_id = ? and name = ? and scope = ? returning next_value - 1", Long.class, t, name, scope);
    }

    // ---- agreements -------------------------------------------------------------------------------------------------------
    private static final String AG = "id, facility_id, facility_name, facility_code, consent_status, license_type, purposes_allowed, compliance_standard, enforce_safe_harbor, prohibit_reidentification, compensation_model, cash_per_hundred_records_xaf, "
            + "hybrid_cash_percentage, hybrid_in_kind_percentage, preferred_partner_id, preferred_in_kind_category, total_records_contributed, accrual_remainder, accrued_balance_xaf, total_cash_disbursed_xaf, total_in_kind_claimed_xaf, "
            + "signatory_director_name, signatory_title, signed_at, legal_contract_hash, created_by_actor, created_at, version";

    private static Integer integer(ResultSet rs, String c) throws SQLException {
        int v = rs.getInt(c);
        return rs.wasNull() ? null : v;
    }

    private static Agreement agreement(ResultSet rs, int n) throws SQLException {
        Set<Purpose> purposes = new TreeSet<>();
        tree(rs.getString("purposes_allowed")).forEach(x -> purposes.add(Purpose.fromDb(x.asString())));
        String cat = rs.getString("preferred_in_kind_category");
        var terms = new Terms(LicenseType.fromDb(rs.getString("license_type")), purposes, Standard.fromDb(rs.getString("compliance_standard")), rs.getBoolean("enforce_safe_harbor"), rs.getBoolean("prohibit_reidentification"));
        var comp = new Compensating(Compensation.fromDb(rs.getString("compensation_model")), rs.getLong("cash_per_hundred_records_xaf"), integer(rs, "hybrid_cash_percentage"), integer(rs, "hybrid_in_kind_percentage"),
                rs.getString("preferred_partner_id"), cat == null ? null : InKindCategory.fromDb(cat));
        return new Agreement(rs.getString("id"), rs.getString("facility_id"), rs.getString("facility_name"), rs.getString("facility_code"), Status.fromDb(rs.getString("consent_status")), terms, comp, rs.getLong("total_records_contributed"),
                rs.getInt("accrual_remainder"), rs.getLong("accrued_balance_xaf"), rs.getLong("total_cash_disbursed_xaf"), rs.getLong("total_in_kind_claimed_xaf"), rs.getString("signatory_director_name"), rs.getString("signatory_title"),
                inst(rs.getTimestamp("signed_at")), rs.getString("legal_contract_hash"), rs.getString("created_by_actor"), inst(rs.getTimestamp("created_at")), rs.getLong("version"));
    }

    private static List<String> purposeNames(Agreement a) { return a.terms().purposesAllowed().stream().map(Purpose::db).sorted().toList(); }

    @Override
    public void insertAgreement(String t, Agreement a) {
        var c = a.compensation();
        jdbc.update("insert into research_ctms.licensing_agreements (tenant_id, id, facility_id, facility_name, facility_code, consent_status, license_type, purposes_allowed, compliance_standard, enforce_safe_harbor, prohibit_reidentification, "
                        + "compensation_model, cash_per_hundred_records_xaf, hybrid_cash_percentage, hybrid_in_kind_percentage, preferred_partner_id, preferred_in_kind_category, created_by_actor, created_at, updated_at, version) values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                        + "on conflict (tenant_id, facility_id) do update set id = excluded.id, facility_name = excluded.facility_name, facility_code = excluded.facility_code, consent_status = excluded.consent_status, license_type = excluded.license_type, "
                        + "purposes_allowed = excluded.purposes_allowed, compliance_standard = excluded.compliance_standard, enforce_safe_harbor = excluded.enforce_safe_harbor, prohibit_reidentification = excluded.prohibit_reidentification, "
                        + "compensation_model = excluded.compensation_model, cash_per_hundred_records_xaf = excluded.cash_per_hundred_records_xaf, hybrid_cash_percentage = excluded.hybrid_cash_percentage, hybrid_in_kind_percentage = excluded.hybrid_in_kind_percentage, "
                        + "preferred_partner_id = excluded.preferred_partner_id, preferred_in_kind_category = excluded.preferred_in_kind_category, created_by_actor = excluded.created_by_actor, created_at = excluded.created_at, updated_at = excluded.updated_at, version = 1 "
                        + "where research_ctms.licensing_agreements.id is null",
                t, a.id(), a.facilityId(), a.facilityName(), a.facilityCode(), a.status().db(), a.terms().licenseType().db(), json(purposeNames(a)), a.terms().complianceStandard().db(), a.terms().enforceSafeHarbor(),
                a.terms().prohibitReidentification(), c.model().db(), c.cashPerHundredRecordsXaf(), c.hybridCashPercentage(), c.hybridInKindPercentage(), c.preferredPartnerId(), c.preferredCategory() == null ? null : c.preferredCategory().db(),
                a.createdByActor(), ts(a.createdAt()), ts(a.createdAt()), a.version());
    }

    @Override
    public Optional<Agreement> findAgreement(String t, String facilityId, boolean forUpdate) {
        return jdbc.query("select " + AG + " from research_ctms.licensing_agreements where tenant_id = ? and facility_id = ? and id is not null" + (forUpdate ? " for update" : ""), JdbcResearchRepository::agreement, t, facilityId).stream().findFirst();
    }

    @Override
    public boolean saveAgreement(String t, Agreement before, Agreement a) {
        var c = a.compensation();
        return jdbc.update("update research_ctms.licensing_agreements set consent_status = ?, license_type = ?, purposes_allowed = ?::jsonb, compliance_standard = ?, compensation_model = ?, hybrid_cash_percentage = ?, hybrid_in_kind_percentage = ?, "
                        + "preferred_partner_id = ?, preferred_in_kind_category = ?, total_records_contributed = ?, accrual_remainder = ?, accrued_balance_xaf = ?, total_cash_disbursed_xaf = ?, total_in_kind_claimed_xaf = ?, signatory_director_name = ?, "
                        + "signatory_title = ?, signed_at = ?, legal_contract_hash = ?, updated_at = now(), version = version + 1 where tenant_id = ? and facility_id = ? and version = ?",
                a.status().db(), a.terms().licenseType().db(), json(purposeNames(a)), a.terms().complianceStandard().db(), c.model().db(), c.hybridCashPercentage(), c.hybridInKindPercentage(), c.preferredPartnerId(),
                c.preferredCategory() == null ? null : c.preferredCategory().db(), a.totalRecordsContributed(), a.accrualRemainder(), a.accruedBalanceXaf(), a.totalCashDisbursedXaf(), a.totalInKindClaimedXaf(), a.signatoryName(), a.signatoryTitle(),
                ts(a.signedAt()), a.contractHash(), t, a.facilityId(), before.version()) > 0;
    }

    @Override
    public Page<Agreement> agreements(String t, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + AG + " from research_ctms.licensing_agreements where tenant_id = ? and id is not null");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) return new Page<>(List.of(), null);
            sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append(")");
            args.addAll(scope);
        }
        if (cursor != null && !cursor.isBlank()) { sql.append(" and facility_id > ?"); args.add(new String(Base64.getUrlDecoder().decode(cursor))); }
        sql.append(" order by facility_id limit ?");
        args.add(limit + 1);
        List<Agreement> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcResearchRepository::agreement, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            next = Base64.getUrlEncoder().withoutPadding().encodeToString(rows.get(rows.size() - 1).facilityId().getBytes());
        }
        return new Page<>(rows, next);
    }

    private static final String LG = "id, facility_id, agreement_id, kind, amount_xaf, records, balance_after_xaf, reference, payout_method, account_hint, product_id, product_name, partner_name, quantity, delivery_status, estimated_arrival, actor, created_at";

    private static LedgerEntry ledger(ResultSet rs, int n) throws SQLException {
        return new LedgerEntry(rs.getString("id"), rs.getString("facility_id"), rs.getString("agreement_id"), rs.getString("kind"), rs.getLong("amount_xaf"), rs.getLong("records"), rs.getLong("balance_after_xaf"), rs.getString("reference"),
                rs.getString("payout_method"), rs.getString("account_hint"), rs.getString("product_id"), rs.getString("product_name"), rs.getString("partner_name"), integer(rs, "quantity"), rs.getString("delivery_status"),
                inst(rs.getTimestamp("estimated_arrival")), rs.getString("actor"), rs.getTimestamp("created_at").toInstant());
    }

    @Override
    public void insertLedger(String t, LedgerEntry e) {
        jdbc.update("insert into research_ctms.licence_ledger (tenant_id, id, facility_id, agreement_id, kind, amount_xaf, records, balance_after_xaf, reference, payout_method, account_hint, product_id, product_name, partner_name, quantity, delivery_status, "
                        + "estimated_arrival, actor, created_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, e.id(), e.facilityId(), e.agreementId(), e.kind(), e.amountXaf(), e.records(), e.balanceAfterXaf(), e.reference(), e.payoutMethod(), e.accountHint(), e.productId(), e.productName(), e.partnerName(), e.quantity(),
                e.deliveryStatus(), ts(e.estimatedArrival()), e.actor(), ts(e.createdAt()));
    }

    @Override
    public Optional<LedgerEntry> findLedger(String t, String facilityId, String id) {
        return jdbc.query("select " + LG + " from research_ctms.licence_ledger where tenant_id = ? and facility_id = ? and id = ?", JdbcResearchRepository::ledger, t, facilityId, id).stream().findFirst();
    }

    @Override
    public Page<LedgerEntry> ledger(String t, String facilityId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + LG + " from research_ctms.licence_ledger where tenant_id = ? and facility_id = ?");
        return page(sql, new ArrayList<>(List.of(t, facilityId)), "created_at", "id", cursor, limit, JdbcResearchRepository::ledger, LedgerEntry::id, LedgerEntry::createdAt);
    }

    // ---- scrubbing log ---------------------------------------------------------------------------------------------------
    private static final String SC = "log_id, occurred_at, operation_type, selected_category, category_label, output_format, record_count, pii_fields_scrubbed_count, compliance_standard, rules_applied, schema_validation_status, certificate_digest_short, zero_phi_attested, recorded_by_actor";

    private static Entry scrub(ResultSet rs, int n) throws SQLException {
        List<String> rules = new ArrayList<>();
        tree(rs.getString("rules_applied")).forEach(x -> rules.add(x.asString()));
        return new Entry(rs.getString("log_id"), rs.getTimestamp("occurred_at").toInstant(), Operation.valueOf(rs.getString("operation_type")), Category.fromDb(rs.getString("selected_category")), rs.getString("category_label"),
                Format.fromDb(rs.getString("output_format")), rs.getLong("record_count"), rs.getLong("pii_fields_scrubbed_count"), rs.getString("compliance_standard"), rules, Validation.valueOf(rs.getString("schema_validation_status")),
                rs.getString("certificate_digest_short"), rs.getBoolean("zero_phi_attested"), rs.getString("recorded_by_actor"));
    }

    @Override
    public Set<String> knownIngestKeys(String t, Set<String> keys) {
        if (keys.isEmpty()) return Set.of();
        return new java.util.HashSet<>(jdbc.queryForList("select external_key from research_ctms.pharmacy_ingest_key where tenant_id = ? and external_key = any (?::varchar[])", String.class, t, keys.toArray(new String[0])));
    }

    @Override
    public boolean insertIngestKey(String t, String key, String facilityId, String dispensationId) {
        return jdbc.update("insert into research_ctms.pharmacy_ingest_key (tenant_id, external_key, facility_id, dispensation_id) values (?,?,?,?) on conflict do nothing", t, key, facilityId, dispensationId) == 1;
    }

    @Override
    public void insertDispensation(String t, String id, com.opeshealth.research_ctms.domain.PharmacyIngest.Record r, java.time.Instant dispensedAt, String actor) {
        jdbc.update("insert into research_ctms.pharmacy_dispensation (tenant_id, id, facility_id, external_key, patient_ref, medication_name, generic_name, atc_code, drug_category, formulation, dosage, frequency, duration_days, quantity_dispensed, unit, indication_icd10, unit_cost, total_cost, dispensed_at, recorded_by_actor) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, id, r.facilityId(), r.fhirExternalKey(), r.patientId(), r.medicationName(), r.genericName(), r.atcCode(), r.drugCategory(), r.formulation(), r.dosage(), r.frequency(), r.durationDays(), java.math.BigDecimal.valueOf(r.quantityDispensed()), r.unit(), r.indicationIcd10(), r.unitCost(), r.totalCost(), java.sql.Timestamp.from(dispensedAt), actor);
    }

    @Override
    public void insertIngestDeadLetter(String t, String id, String facilityId, String errorsJson, String digest) {
        jdbc.update("insert into research_ctms.pharmacy_ingest_dead_letter (tenant_id, id, facility_id, errors, payload_digest) values (?,?,?,?::jsonb,?)", t, id, facilityId, errorsJson, digest);
    }

    @Override
    public Optional<com.opeshealth.research_ctms.domain.StudySalts.Salt> findSalt(String t, String protocolId, boolean forUpdate) {
        return jdbc.query("select protocol_id, salt, key_version from research_ctms.study_protocol_salts where tenant_id = ? and protocol_id = ?" + (forUpdate ? " for update" : ""),
                (rs, i) -> new com.opeshealth.research_ctms.domain.StudySalts.Salt(rs.getString(1), rs.getString(2), rs.getInt(3)), t, protocolId).stream().findFirst();
    }

    @Override
    public void upsertSalt(String t, com.opeshealth.research_ctms.domain.StudySalts.Salt s, String actor) {
        jdbc.update("insert into research_ctms.study_protocol_salts (tenant_id, protocol_id, key_version, salt, created_by) values (?,?,?,?,?) on conflict (tenant_id, protocol_id) do update set key_version = excluded.key_version, salt = excluded.salt, created_by = excluded.created_by, created_at = now()",
                t, s.protocolId(), s.keyVersion(), s.salt(), actor);
    }

    @Override
    public void insertSaltRotation(String t, String protocolId, int keyVersion, String actor) {
        jdbc.update("insert into research_ctms.study_salt_rotation (tenant_id, protocol_id, key_version, rotated_by) values (?,?,?,?)", t, protocolId, keyVersion, actor);
    }

    @Override
    public List<Entry> allScrubbing(String t, int max) {
        return jdbc.query("select " + SC + " from research_ctms.scrubbing_log where tenant_id = ? order by occurred_at desc, log_id desc limit ?", JdbcResearchRepository::scrub, t, max);
    }

    @Override
    public void insertScrubbing(String t, Entry e) {
        jdbc.update("insert into research_ctms.scrubbing_log (tenant_id, log_id, occurred_at, operation_type, selected_category, category_label, output_format, record_count, pii_fields_scrubbed_count, compliance_standard, rules_applied, "
                        + "schema_validation_status, certificate_digest_short, zero_phi_attested, recorded_by_actor) values (?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?)",
                t, e.logId(), ts(e.occurredAt()), e.operation().name(), e.category().db(), e.categoryLabel(), e.format().db(), e.recordCount(), e.piiFieldsScrubbedCount(), e.complianceStandard(), json(e.rulesApplied()),
                e.validation().name(), e.certificateDigestShort(), e.zeroPhiAttested(), e.recordedByActor());
    }

    @Override
    public Page<Entry> scrubbing(String t, Category category, Operation operation, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SC + " from research_ctms.scrubbing_log where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (category != null) { sql.append(" and selected_category = ?"); args.add(category.db()); }
        if (operation != null) { sql.append(" and operation_type = ?"); args.add(operation.name()); }
        return page(sql, args, "occurred_at", "log_id", cursor, limit, JdbcResearchRepository::scrub, Entry::logId, Entry::occurredAt);
    }

    // ---- pipelines ------------------------------------------------------------------------------------------------------
    private static final String PL = "id, name, description, preset_origin, pseudonym_salt, pseudonym_prefix, age_strategy, temporal_strategy, geo_strategy, standard_rules, custom_rules, created_by_actor, created_at, updated_at, retired_at, version";

    private static Pipeline pipeline(ResultSet rs, int n) throws SQLException {
        JsonNode sr = tree(rs.getString("standard_rules"));
        var standard = new StandardRules(sr.get("scrubNames").asBoolean(), sr.get("scrubPhones").asBoolean(), sr.get("scrubEmails").asBoolean(), sr.get("scrubDates").asBoolean(), sr.get("scrubNationalIds").asBoolean(),
                sr.get("scrubLocations").asBoolean(), sr.get("clampOver89").asBoolean());
        List<CustomRule> rules = new ArrayList<>();
        tree(rs.getString("custom_rules")).forEach(r -> rules.add(new CustomRule(r.get("id").asString(), r.get("name").asString(), r.has("description") && !r.get("description").isNull() ? r.get("description").asString() : null,
                RuleType.fromDb(r.get("ruleType").asString()), r.get("pattern").asString(), r.get("replacement").asString(), Scope.fromDb(r.get("scope").asString()), r.get("caseSensitive").asBoolean(), r.get("enabled").asBoolean())));
        return new Pipeline(rs.getString("id"), rs.getString("name"), rs.getString("description"), Origin.fromDb(rs.getString("preset_origin")), rs.getString("pseudonym_salt"), rs.getString("pseudonym_prefix"),
                Age.fromDb(rs.getString("age_strategy")), Temporal.fromDb(rs.getString("temporal_strategy")), Geo.fromDb(rs.getString("geo_strategy")), standard, rules, rs.getString("created_by_actor"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), inst(rs.getTimestamp("retired_at")), rs.getLong("version"));
    }

    private static String rulesJson(Pipeline p) {
        return json(p.customRules().stream().map(r -> {
            var m = new java.util.LinkedHashMap<String, Object>();
            m.put("id", r.id()); m.put("name", r.name()); m.put("description", r.description()); m.put("ruleType", r.ruleType().db()); m.put("pattern", r.pattern()); m.put("replacement", r.replacement());
            m.put("scope", r.scope().db()); m.put("caseSensitive", r.caseSensitive()); m.put("enabled", r.enabled());
            return m;
        }).toList());
    }

    @Override
    public void insertPipeline(String t, Pipeline p) {
        jdbc.update("insert into research_ctms.deid_pipeline (tenant_id, id, name, description, preset_origin, pseudonym_salt, pseudonym_prefix, age_strategy, temporal_strategy, geo_strategy, standard_rules, custom_rules, created_by_actor, created_at, "
                        + "updated_at, retired_at, version) values (?,?,?,?,?,?,?,?,?,?,?::jsonb,?::jsonb,?,?,?,?,?)",
                t, p.id(), p.name(), p.description(), p.origin().db(), p.pseudonymSalt(), p.pseudonymPrefix(), p.age().db(), p.temporal().db(), p.geo().db(), json(p.standardRules()), rulesJson(p), p.createdByActor(), ts(p.createdAt()),
                ts(p.updatedAt()), ts(p.retiredAt()), p.version());
    }

    @Override
    public Optional<Pipeline> findPipeline(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + PL + " from research_ctms.deid_pipeline where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcResearchRepository::pipeline, t, id).stream().findFirst();
    }

    @Override
    public boolean savePipeline(String t, Pipeline before, Pipeline a) {
        return jdbc.update("update research_ctms.deid_pipeline set name = ?, description = ?, pseudonym_salt = ?, pseudonym_prefix = ?, age_strategy = ?, temporal_strategy = ?, geo_strategy = ?, standard_rules = ?::jsonb, custom_rules = ?::jsonb, "
                        + "updated_at = ?, retired_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.name(), a.description(), a.pseudonymSalt(), a.pseudonymPrefix(), a.age().db(), a.temporal().db(), a.geo().db(), json(a.standardRules()), rulesJson(a), ts(a.updatedAt()), ts(a.retiredAt()), t, a.id(), before.version()) > 0;
    }

    @Override
    public boolean liveNameTaken(String t, String name, String exceptId) {
        Integer n = jdbc.queryForObject("select count(*) from research_ctms.deid_pipeline where tenant_id = ? and lower(name) = lower(?) and retired_at is null and (?::text is null or id <> ?)", Integer.class, t, name, exceptId, exceptId);
        return n != null && n > 0;
    }

    @Override
    public Page<Pipeline> pipelines(String t, Origin origin, boolean includeRetired, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + PL + " from research_ctms.deid_pipeline where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (origin != null) { sql.append(" and preset_origin = ?"); args.add(origin.db()); }
        if (!includeRetired) sql.append(" and retired_at is null");
        return page(sql, args, "created_at", "id", cursor, limit, JdbcResearchRepository::pipeline, Pipeline::id, Pipeline::createdAt);
    }

    // ---- de-identified export jobs and payload artefacts ----------------------------------------------------------------------
    @Override
    public Map<String, String> consentByFacility(String t, Set<String> facilityIds) {
        if (facilityIds.isEmpty()) return Map.of();
        Map<String, String> out = new LinkedHashMap<>();
        jdbc.query("select facility_id, consent_status from research_ctms.licensing_agreements where tenant_id = ? and facility_id in (" + String.join(",", Collections.nCopies(facilityIds.size(), "?")) + ")",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> { out.put(rs.getString(1), rs.getString(2)); }, concat(t, facilityIds));
        return out;
    }

    private static Object[] concat(String first, Set<String> rest) {
        List<Object> a = new ArrayList<>();
        a.add(first);
        a.addAll(new TreeSet<>(rest));
        return a.toArray();
    }

    private static final String JB = "id, pipeline_id, pipeline_version, irb_protocol, intended_use, k_threshold, requested_facility_ids, included_facility_ids, excluded_facility_ids, cross_facility, requested_by_actor, requested_at, status, started_at, "
            + "finished_at, error_code, error_message, version";

    private static List<String> strings(String jsonArray) {
        List<String> out = new ArrayList<>();
        tree(jsonArray).forEach(x -> out.add(x.asString()));
        return out;
    }

    private static Job exportJob(ResultSet rs, int n) throws SQLException {
        var request = new ExportJobs.Request(rs.getString("pipeline_id"), rs.getString("irb_protocol"), rs.getString("intended_use"), rs.getInt("k_threshold"), new TreeSet<>(strings(rs.getString("requested_facility_ids"))));
        return new Job(rs.getString("id"), request, rs.getLong("pipeline_version"), strings(rs.getString("included_facility_ids")), strings(rs.getString("excluded_facility_ids")), rs.getBoolean("cross_facility"),
                rs.getString("requested_by_actor"), rs.getTimestamp("requested_at").toInstant(), ExportJobs.Status.fromDb(rs.getString("status")), inst(rs.getTimestamp("started_at")), inst(rs.getTimestamp("finished_at")),
                rs.getString("error_code"), rs.getString("error_message"), rs.getLong("version"));
    }

    @Override
    public void insertExportJob(String t, Job j) {
        jdbc.update("insert into research_ctms.export_job (tenant_id, id, pipeline_id, pipeline_version, irb_protocol, intended_use, k_threshold, requested_facility_ids, included_facility_ids, excluded_facility_ids, cross_facility, requested_by_actor, "
                        + "requested_at, status, started_at, finished_at, error_code, error_message, version) values (?,?,?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb,?,?,?,?,?,?,?,?,?)",
                t, j.id(), j.request().pipelineId(), j.pipelineVersion(), j.request().irbProtocol(), j.request().intendedUse(), j.request().kAnonymityThreshold(), json(new TreeSet<>(j.request().facilityIds())), json(j.includedFacilityIds()),
                json(j.excludedFacilityIds()), j.crossFacility(), j.requestedBy(), ts(j.requestedAt()), j.status().db(), ts(j.startedAt()), ts(j.finishedAt()), j.errorCode(), j.errorMessage(), j.version());
    }

    @Override
    public Optional<Job> findExportJob(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + JB + " from research_ctms.export_job where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcResearchRepository::exportJob, t, id).stream().findFirst();
    }

    @Override
    public boolean saveExportJob(String t, Job before, Job a) {
        return jdbc.update("update research_ctms.export_job set status = ?, included_facility_ids = ?::jsonb, excluded_facility_ids = ?::jsonb, started_at = ?, finished_at = ?, error_code = ?, error_message = ?, version = version + 1 "
                        + "where tenant_id = ? and id = ? and version = ?", a.status().db(), json(a.includedFacilityIds()), json(a.excludedFacilityIds()), ts(a.startedAt()), ts(a.finishedAt()), a.errorCode(), a.errorMessage(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Job> exportJobs(String t, ExportJobsStatusFilter status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + JB + " from research_ctms.export_job where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null && status != ExportJobsStatusFilter.ANY) { sql.append(" and status = ?"); args.add(status.name().toLowerCase()); }
        return page(sql, args, "requested_at", "id", cursor, limit, JdbcResearchRepository::exportJob, Job::id, Job::requestedAt);
    }

    private static final String AF = "job_id, filename, mime_type, record_count, source_record_count, removed_by_k_anonymity, records_by_facility, checksum_sha256, byte_size, zero_phi_attested, residual_phi_hits, certificate_id, certificate_status, scrubbing_log_id, created_at";

    private static Artefact artefact(ResultSet rs, int n) throws SQLException {
        Map<String, Long> byFacility = new LinkedHashMap<>();
        tree(rs.getString("records_by_facility")).properties().forEach(e -> byFacility.put(e.getKey(), e.getValue().asLong()));
        return new Artefact(rs.getString("job_id"), rs.getString("filename"), rs.getString("mime_type"), rs.getLong("record_count"), rs.getLong("source_record_count"), rs.getLong("removed_by_k_anonymity"), byFacility,
                rs.getString("checksum_sha256"), rs.getLong("byte_size"), rs.getBoolean("zero_phi_attested"), rs.getLong("residual_phi_hits"), rs.getString("certificate_id"), rs.getString("certificate_status"),
                rs.getString("scrubbing_log_id"), rs.getTimestamp("created_at").toInstant());
    }

    @Override
    public void insertArtefact(String t, Artefact a, String payload) {
        jdbc.update("insert into research_ctms.export_payload (tenant_id, job_id, filename, mime_type, record_count, source_record_count, removed_by_k_anonymity, records_by_facility, checksum_sha256, byte_size, payload, zero_phi_attested, "
                        + "residual_phi_hits, certificate_id, certificate_status, scrubbing_log_id, created_at) values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?)",
                t, a.jobId(), a.filename(), a.mimeType(), a.recordCount(), a.sourceRecordCount(), a.removedByKAnonymity(), json(new java.util.TreeMap<>(a.recordsByFacility())), a.checksumSha256(), a.byteSize(), payload, a.zeroPhiAttested(),
                a.residualPhiHits(), a.certificateId(), a.certificateStatus(), a.scrubbingLogId(), ts(a.createdAt()));
    }

    @Override
    public Optional<Artefact> findArtefact(String t, String jobId) {
        return jdbc.query("select " + AF + " from research_ctms.export_payload where tenant_id = ? and job_id = ?", JdbcResearchRepository::artefact, t, jobId).stream().findFirst();
    }

    // ---- legacy import (Pass 6J) ---------------------------------------------------------------------------------------------
    @Override
    public Optional<Agreement> findAgreementById(String t, String id) {
        return jdbc.query("select " + AG + " from research_ctms.licensing_agreements where tenant_id = ? and id = ?", JdbcResearchRepository::agreement, t, id).stream().findFirst();
    }

    @Override
    public boolean importAgreement(String t, Agreement a) {
        var c = a.compensation();
        return jdbc.update("insert into research_ctms.licensing_agreements (tenant_id, id, facility_id, facility_name, facility_code, consent_status, license_type, purposes_allowed, compliance_standard, enforce_safe_harbor, prohibit_reidentification, "
                        + "compensation_model, cash_per_hundred_records_xaf, hybrid_cash_percentage, hybrid_in_kind_percentage, preferred_partner_id, preferred_in_kind_category, total_records_contributed, accrual_remainder, accrued_balance_xaf, "
                        + "total_cash_disbursed_xaf, total_in_kind_claimed_xaf, signatory_director_name, signatory_title, signed_at, legal_contract_hash, created_by_actor, created_at, updated_at, version) "
                        + "values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                        + "on conflict (tenant_id, facility_id) do update set id = excluded.id, facility_name = excluded.facility_name, facility_code = excluded.facility_code, consent_status = excluded.consent_status, license_type = excluded.license_type, "
                        + "purposes_allowed = excluded.purposes_allowed, compliance_standard = excluded.compliance_standard, enforce_safe_harbor = excluded.enforce_safe_harbor, prohibit_reidentification = excluded.prohibit_reidentification, "
                        + "compensation_model = excluded.compensation_model, cash_per_hundred_records_xaf = excluded.cash_per_hundred_records_xaf, hybrid_cash_percentage = excluded.hybrid_cash_percentage, hybrid_in_kind_percentage = excluded.hybrid_in_kind_percentage, "
                        + "preferred_partner_id = excluded.preferred_partner_id, preferred_in_kind_category = excluded.preferred_in_kind_category, total_records_contributed = excluded.total_records_contributed, accrual_remainder = excluded.accrual_remainder, "
                        + "accrued_balance_xaf = excluded.accrued_balance_xaf, total_cash_disbursed_xaf = excluded.total_cash_disbursed_xaf, total_in_kind_claimed_xaf = excluded.total_in_kind_claimed_xaf, signatory_director_name = excluded.signatory_director_name, "
                        + "signatory_title = excluded.signatory_title, signed_at = excluded.signed_at, legal_contract_hash = excluded.legal_contract_hash, created_by_actor = excluded.created_by_actor, created_at = excluded.created_at, updated_at = excluded.updated_at, version = 1 "
                        + "where research_ctms.licensing_agreements.id is null",
                t, a.id(), a.facilityId(), a.facilityName(), a.facilityCode(), a.status().db(), a.terms().licenseType().db(), json(purposeNames(a)), a.terms().complianceStandard().db(), a.terms().enforceSafeHarbor(),
                a.terms().prohibitReidentification(), c.model().db(), c.cashPerHundredRecordsXaf(), c.hybridCashPercentage(), c.hybridInKindPercentage(), c.preferredPartnerId(), c.preferredCategory() == null ? null : c.preferredCategory().db(),
                a.totalRecordsContributed(), a.accrualRemainder(), a.accruedBalanceXaf(), a.totalCashDisbursedXaf(), a.totalInKindClaimedXaf(), a.signatoryName(), a.signatoryTitle(), ts(a.signedAt()), a.contractHash(),
                a.createdByActor(), ts(a.createdAt()), ts(a.createdAt()), a.version()) > 0;
    }

    @Override
    public boolean ledgerIdOrReferenceTaken(String t, String id, String reference) {
        Integer n = jdbc.queryForObject("select count(*) from research_ctms.licence_ledger where tenant_id = ? and (id = ? or reference = ?)", Integer.class, t, id, reference);
        return n != null && n > 0;
    }

    @Override
    public List<LedgerEntry> ledgerOfAgreement(String t, String agreementId) {
        return jdbc.query("select " + LG + " from research_ctms.licence_ledger where tenant_id = ? and agreement_id = ? order by id", JdbcResearchRepository::ledger, t, agreementId);
    }

    @Override
    public Optional<Entry> findScrubbing(String t, String logId) {
        return jdbc.query("select " + SC + " from research_ctms.scrubbing_log where tenant_id = ? and log_id = ?", JdbcResearchRepository::scrub, t, logId).stream().findFirst();
    }
}
