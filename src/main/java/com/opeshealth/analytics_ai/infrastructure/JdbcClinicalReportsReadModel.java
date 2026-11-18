package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.ClinicalReportsReadModel;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * One aggregate query per report over the owning modules' tables (read-only, as the population read model does). RLS comes from the surrounding
 * tenant transaction; the tenant and the facility scope are in every predicate too. Only aggregates leave: no patient id or name is selected.
 */
public class JdbcClinicalReportsReadModel implements ClinicalReportsReadModel {
    private final JdbcTemplate jdbc;

    public JdbcClinicalReportsReadModel(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String mins(String a, String b) { return "extract(epoch from (" + b + " - " + a + ")) / 60.0"; }
    private static String pct(double p, String expr) { return "round((percentile_cont(" + p + ") within group (order by " + expr + "))::numeric, 1)"; }

    /** Facility predicate on column {@code col}: all facilities => none; an empty scope => only rows without a facility. */
    private static String scope(String col, Set<String> facilities, List<Object> args) {
        if (facilities.contains(TenantContext.ALL_FACILITIES)) return "";
        if (facilities.isEmpty()) return " and " + col + " is null";
        args.addAll(facilities);
        return " and (" + col + " is null or " + col + " in (" + String.join(",", Collections.nCopies(facilities.size(), "?")) + "))";
    }

    @Override
    public Integer configuredMinCellSize(String tenantId) {
        List<Integer> l = jdbc.query("select min_cell_size from analytics_ai.reporting_config where tenant_id = ?", (rs, n) -> (Integer) rs.getObject("min_cell_size"), tenantId);
        return l.isEmpty() ? null : l.get(0);
    }

    @Override
    public List<Map<String, Object>> run(String id, String tenant, Set<String> fac, LocalDate from, LocalDate to, LocalDate today, int limit) {
        List<Object> a = new ArrayList<>();
        Date f = Date.valueOf(from), t = Date.valueOf(to);
        String sql;
        switch (id) {
            case "opd-morbidity" -> {
                a.add(tenant); a.add(f); a.add(t);
                sql = "select encounter_date as date, coalesce(substring(upper(btrim(primary_diagnosis)) from '^([A-Z][0-9]{2}(\\.[0-9A-Z]{1,4})?)([^0-9A-Z.]|$)'), 'UNCODED') as icd10, count(*) as encounters"
                    + " from outpatient_clinical.encounter where tenant_id = ? and encounter_date between ? and ?" + scope("facility_id", fac, a)
                    + " group by 1, 2 order by 1, 3 desc, 2 limit ?";
            }
            case "lab-turnaround" -> {
                a.add(tenant); a.add(f); a.add(t);
                String oc = mins("requested_at", "collected_at"), cr = mins("collected_at", "completed_at"), or = mins("requested_at", "completed_at");
                sql = "select test_category as \"testCategory\", count(*) as orders, count(completed_at) as resulted,"
                    + pct(0.5, oc) + " as \"medianOrderToCollectMin\", " + pct(0.9, oc) + " as \"p90OrderToCollectMin\", "
                    + pct(0.5, cr) + " as \"medianCollectToResultMin\", " + pct(0.9, cr) + " as \"p90CollectToResultMin\", "
                    + pct(0.5, or) + " as \"medianOrderToResultMin\", " + pct(0.9, or) + " as \"p90OrderToResultMin\""
                    + " from diagnostics.lab_order where tenant_id = ? and status <> 'cancelled' and requested_at >= ? and requested_at < (?::date + 1)" + scope("facility_id", fac, a)
                    + " group by 1 order by 1 limit ?";
            }
            case "lab-critical-notification" -> {
                a.add(tenant); a.add(tenant); a.add(f); a.add(t);
                sql = "with x as (select o.test_category, o.completed_at, (select min(e.called_at) from diagnostics.lab_critical_escalation e where e.tenant_id = ? and e.lab_order_id = o.id) as called_at,"
                    + " exists (select 1 from diagnostics.lab_critical_escalation e where e.tenant_id = o.tenant_id and e.lab_order_id = o.id and e.read_back_confirmed) as rb"
                    + " from diagnostics.lab_order o where o.tenant_id = ? and o.has_critical and o.completed_at >= ? and o.completed_at < (?::date + 1)" + scope("o.facility_id", fac, a) + ")"
                    + " select test_category as \"testCategory\", count(*) as \"criticalResults\", count(called_at) as notified, count(*) filter (where rb) as \"readBackConfirmed\","
                    + " round(100.0 * count(called_at) / count(*), 1) as \"notifiedPct\", " + pct(0.5, mins("completed_at", "called_at")) + " as \"medianResultToCallMin\""
                    + " from x group by 1 order by 1 limit ?";
            }
            case "radiology-turnaround" -> {
                a.add(tenant); a.add(f); a.add(t);
                String oc = mins("ordered_at", "completed_at");
                sql = "select study_type as \"studyType\", count(*) as ordered, count(completed_at) as completed, " + pct(0.5, oc) + " as \"medianOrderToCompleteMin\", " + pct(0.9, oc) + " as \"p90OrderToCompleteMin\""
                    + " from diagnostics.radiology_study where tenant_id = ? and status <> 'rejected' and ordered_at >= ? and ordered_at < (?::date + 1)" + scope("facility_id", fac, a)
                    + " group by 1 order by 1 limit ?";
            }
            case "inpatient-census" -> {
                a.add(tenant); a.add(tenant); a.add(f); a.add(t); a.add(tenant); a.add(f); a.add(t); a.add(tenant);
                sql = "select w.name as ward, w.capacity as capacity,"
                    + " (select count(*) from inpatient_acute.bed b where b.tenant_id = ? and b.ward_id = w.id and b.status = 'occupied') as \"occupiedNow\","
                    + " (select count(*) from inpatient_acute.admission ad where ad.tenant_id = ? and ad.ward_id = w.id and ad.admitted_at >= ? and ad.admitted_at < (?::date + 1)) as admissions,"
                    + " d.discharges as discharges, d.alos as \"alosDays\""
                    + " from inpatient_acute.ward w left join lateral (select count(*) as discharges, round(avg(extract(epoch from (ad.discharged_at - ad.admitted_at)) / 86400.0)::numeric, 1) as alos"
                    + " from inpatient_acute.admission ad where ad.tenant_id = ? and ad.ward_id = w.id and ad.status = 'discharged' and ad.discharged_at >= ? and ad.discharged_at < (?::date + 1)) d on true"
                    + " where w.tenant_id = ?" + scope("w.facility_id", fac, a) + " order by w.name, w.id limit ?";
            }
            case "appointment-no-show" -> {
                a.add(tenant); a.add(f); a.add(t);
                sql = "select visit_type_code as \"visitType\", count(*) as booked, count(*) filter (where status = 'checked_in') as \"checkedIn\", count(*) filter (where status = 'no_show') as \"noShow\","
                    + " count(*) filter (where status = 'cancelled') as cancelled,"
                    + " round(100.0 * count(*) filter (where status = 'no_show') / nullif(count(*) filter (where status in ('checked_in', 'no_show')), 0), 1) as \"noShowPct\""
                    + " from outpatient_clinical.appointment where tenant_id = ? and starts_at >= ? and starts_at < (?::date + 1)" + scope("facility_id", fac, a)
                    + " group by 1 order by 1 limit ?";
            }
            case "queue-waiting-time" -> {
                a.add(tenant); a.add(f); a.add(t);
                String w = mins("m.entered_at", "m.called_at"), s = mins("m.called_at", "m.served_at");
                sql = "select m.service_point_code as \"servicePoint\", count(*) as visits, " + pct(0.5, w) + " as \"medianWaitMin\", " + pct(0.9, w) + " as \"p90WaitMin\", " + pct(0.5, s) + " as \"medianServiceMin\""
                    + " from outpatient_clinical.queue_movement m join outpatient_clinical.queue_ticket q on q.tenant_id = m.tenant_id and q.id = m.ticket_id"
                    + " where m.tenant_id = ? and m.entered_at >= ? and m.entered_at < (?::date + 1)" + scope("q.facility_id", fac, a)
                    + " group by 1 order by 1 limit ?";
            }
            case "stock-expiry" -> {
                a.add(Date.valueOf(today)); a.add(tenant); a.add(f); a.add(t);
                sql = "select name as item, batch_number as batch, expiry_date::text as \"expiryDate\", on_hand as \"onHand\", unit, status as \"lotStatus\", (expiry_date - ?::date) as \"daysToExpiry\""
                    + " from orders_medication.stock_lot where tenant_id = ? and on_hand > 0 and expiry_date between ? and ?" + scope("facility_id", fac, a)
                    + " order by expiry_date, name, id limit ?";
            }
            case "births-deaths" -> {
                List<Object> b = new ArrayList<>();
                b.add(tenant); b.add(f); b.add(t);
                String s1 = scope("facility_id", fac, b);
                b.add(tenant); b.add(f); b.add(t);
                String s2 = scope("facility_id", fac, b);
                a = b;
                sql = "with ev as (select to_char(recorded_at, 'YYYY-MM') as month, kind from inpatient_acute.neonatal_form_record where tenant_id = ? and kind in ('birth_notification', 'live_birth_certificate', 'perinatal_death_notification')"
                    + " and recorded_at >= ? and recorded_at < (?::date + 1)" + s1
                    + " union all select to_char(outcome_at, 'YYYY-MM'), 'ed_death' from outpatient_clinical.emergency_visit where tenant_id = ? and outcome = 'death' and outcome_at >= ? and outcome_at < (?::date + 1)" + s2 + ")"
                    + " select month, count(*) filter (where kind = 'birth_notification') as \"birthNotifications\", count(*) filter (where kind = 'live_birth_certificate') as \"liveBirthCertificates\","
                    + " count(*) filter (where kind = 'perinatal_death_notification') as \"perinatalDeaths\", count(*) filter (where kind = 'ed_death') as \"edDeaths\" from ev group by 1 order by 1 limit ?";
            }
            default -> throw new IllegalArgumentException("report has no query");
        }
        a.add(limit);
        return jdbc.query(sql, (rs, n) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            var md = rs.getMetaData();
            for (int i = 1; i <= md.getColumnCount(); i++) {
                Object v = rs.getObject(i);
                if (v instanceof java.sql.Date d) v = d.toLocalDate().toString();
                else if (v instanceof java.math.BigDecimal bd) v = bd.doubleValue();
                m.put(md.getColumnLabel(i), v);
            }
            if (id.equals("inpatient-census")) {
                long cap = ((Number) m.get("capacity")).longValue();
                long occ = ((Number) m.get("occupiedNow")).longValue();
                Map<String, Object> o = new LinkedHashMap<>();
                o.put("ward", m.get("ward")); o.put("capacity", cap); o.put("occupiedNow", occ);
                o.put("occupancyPctNow", cap == 0 ? null : Math.round(1000.0 * occ / cap) / 10.0);
                o.put("admissions", m.get("admissions")); o.put("discharges", m.get("discharges")); o.put("alosDays", m.get("alosDays")); o.put("deaths", null);
                return o;
            }
            return m;
        }, a.toArray());
    }
}
