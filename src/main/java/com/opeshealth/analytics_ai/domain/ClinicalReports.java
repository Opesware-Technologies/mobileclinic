package com.opeshealth.analytics_ai.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Catalogue of the clinical and operational reports (aggregates only) and the pure helpers they share: small-cell suppression and CSV.
 * Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). A report whose data is not captured anywhere in the Java data model is listed with
 * {@code dataSource = false} and a reason; running it is a 409, never an invented number.
 */
public final class ClinicalReports {
    private ClinicalReports() {}

    /** Platform minimum cell size (owner decision 2026-11-18): a clinic may raise it, never lower it for these reports. */
    public static final int PLATFORM_MIN_CELL_SIZE = 5;
    /** Rows returned at most per run; the response says when it was cut. */
    public static final int MAX_ROWS = 500;
    /** Longest date range one run may cover (inclusive days). */
    public static final int MAX_RANGE_DAYS = 366;

    public record Param(String name, String type, boolean required, String descriptionEn, String descriptionFr) {}
    public record Column(String key, String labelEn, String labelFr, boolean patientCount) {}
    public record Report(String id, String titleEn, String titleFr, Set<String> roles, List<Param> params, List<Column> columns, boolean dataSource, String noDataSourceReason) {
        public boolean allows(Set<String> callerRoles) { return callerRoles.stream().anyMatch(roles::contains); }
    }
    public record Row(Map<String, Object> values, List<String> suppressed) {}
    public record Table(Report report, String from, String to, String facilityId, int minCellSize, List<Row> rows, boolean truncated, List<String> notes) {}

    static final Param FROM = new Param("from", "date", true, "First day (inclusive), YYYY-MM-DD", "Premier jour (inclus), AAAA-MM-JJ");
    static final Param TO = new Param("to", "date", true, "Last day (inclusive), YYYY-MM-DD; at most 366 days after from", "Dernier jour (inclus), AAAA-MM-JJ ; au plus 366 jours après from");
    static final Param FACILITY = new Param("facilityId", "string", false, "One facility within the caller's scope (default: all of them)", "Un établissement dans le périmètre de l'utilisateur (par défaut : tous)");
    static final List<Param> STD = List.of(FROM, TO, FACILITY);

    static Column c(String k, String en, String fr) { return new Column(k, en, fr, false); }
    static Column n(String k, String en, String fr) { return new Column(k, en, fr, true); }

    private static final Set<String> CLIN = Set.of("admin", "clinician");
    public static final List<Report> ALL = List.of(
        new Report("opd-morbidity", "OPD daily morbidity by ICD-10", "Morbidité quotidienne en consultation externe par CIM-10", CLIN, STD,
            List.of(c("date", "Date", "Date"), c("icd10", "ICD-10 code", "Code CIM-10"), n("encounters", "Encounters", "Consultations")), true, null),
        new Report("lab-turnaround", "Laboratory turnaround times", "Délais de rendu du laboratoire", Set.of("admin", "clinician", "lab_technician"), STD,
            List.of(c("testCategory", "Test category", "Catégorie d'analyse"), c("orders", "Orders", "Demandes"), c("resulted", "Resulted", "Résultats rendus"),
                c("medianOrderToCollectMin", "Median order to collection (min)", "Médiane demande-prélèvement (min)"), c("p90OrderToCollectMin", "90th pct order to collection (min)", "90e centile demande-prélèvement (min)"),
                c("medianCollectToResultMin", "Median collection to result (min)", "Médiane prélèvement-résultat (min)"), c("p90CollectToResultMin", "90th pct collection to result (min)", "90e centile prélèvement-résultat (min)"),
                c("medianOrderToResultMin", "Median order to result (min)", "Médiane demande-résultat (min)"), c("p90OrderToResultMin", "90th pct order to result (min)", "90e centile demande-résultat (min)")), true, null),
        new Report("lab-critical-notification", "Critical result notification compliance", "Conformité de la notification des résultats critiques", Set.of("admin", "clinician", "lab_technician"), STD,
            List.of(c("testCategory", "Test category", "Catégorie d'analyse"), c("criticalResults", "Critical results", "Résultats critiques"), c("notified", "Notification documented", "Notification documentée"),
                c("readBackConfirmed", "Read-back confirmed", "Relecture confirmée"), c("notifiedPct", "Documented (%)", "Documentés (%)"),
                c("medianResultToCallMin", "Median result to call (min)", "Médiane résultat-appel (min)")), true, null),
        new Report("radiology-turnaround", "Radiology turnaround times", "Délais de rendu de l'imagerie", Set.of("admin", "clinician", "radiographer"), STD,
            List.of(c("studyType", "Study type", "Type d'examen"), c("ordered", "Ordered", "Demandés"), c("completed", "Completed", "Terminés"),
                c("medianOrderToCompleteMin", "Median order to report (min)", "Médiane demande-compte rendu (min)"), c("p90OrderToCompleteMin", "90th pct order to report (min)", "90e centile demande-compte rendu (min)")), true, null),
        new Report("inpatient-census", "Inpatient census, occupancy and length of stay", "Recensement hospitalier, occupation et durée de séjour", Set.of("admin", "clinician", "triage_nurse", "ward_nurse"), STD,
            List.of(c("ward", "Ward", "Service"), c("capacity", "Capacity (beds)", "Capacité (lits)"), c("occupiedNow", "Occupied now", "Occupés maintenant"), c("occupancyPctNow", "Occupancy now (%)", "Occupation actuelle (%)"),
                n("admissions", "Admissions", "Admissions"), n("discharges", "Discharges", "Sorties"), c("alosDays", "Average length of stay (days)", "Durée moyenne de séjour (jours)"),
                c("deaths", "Deaths", "Décès")), true, null),
        new Report("appointment-no-show", "Appointment no-show rate", "Taux d'absence aux rendez-vous", Set.of("admin", "triage_nurse"), STD,
            List.of(c("visitType", "Visit type", "Type de visite"), c("booked", "Appointments", "Rendez-vous"), c("checkedIn", "Checked in", "Présents"), c("noShow", "No-show", "Absents"),
                c("cancelled", "Cancelled", "Annulés"), c("noShowPct", "No-show rate (%)", "Taux d'absence (%)")), true, null),
        new Report("queue-waiting-time", "Queue waiting times", "Temps d'attente en file", Set.of("admin", "triage_nurse"), STD,
            List.of(c("servicePoint", "Service point", "Point de service"), c("visits", "Queue entries", "Passages"), c("medianWaitMin", "Median wait to call (min)", "Attente médiane avant appel (min)"),
                c("p90WaitMin", "90th pct wait to call (min)", "90e centile d'attente (min)"), c("medianServiceMin", "Median call to served (min)", "Médiane appel-service (min)")), true, null),
        new Report("stock-expiry", "Stock expiry", "Péremption du stock", Set.of("admin", "pharmacist"), STD,
            List.of(c("item", "Item", "Article"), c("batch", "Batch", "Lot"), c("expiryDate", "Expiry date", "Date de péremption"), c("onHand", "On hand", "En stock"),
                c("unit", "Unit", "Unité"), c("lotStatus", "Lot status", "Statut du lot"), c("daysToExpiry", "Days to expiry", "Jours avant péremption")), true, null),
        new Report("births-deaths", "Births and deaths register summary", "Résumé du registre des naissances et décès", CLIN, STD,
            List.of(c("month", "Month", "Mois"), n("birthNotifications", "Birth notifications", "Déclarations de naissance"), n("liveBirthCertificates", "Live birth certificates", "Certificats de naissance vivante"),
                n("perinatalDeaths", "Perinatal death notifications", "Notifications de décès périnatal"), n("edDeaths", "Emergency deaths", "Décès aux urgences")), true, null),
        new Report("ed-door-to-doctor", "Emergency door-to-doctor and left without being seen", "Urgences : délai porte-médecin et départs sans consultation", Set.of("admin", "clinician", "triage_nurse"), STD, List.of(), false,
            "Emergency visits record a workflow stage and a final outcome but no timestamp for the first clinician contact and no 'left without being seen' outcome, so neither measure can be computed."),
        new Report("theatre-utilisation", "Theatre utilisation and cancellations", "Utilisation du bloc opératoire et annulations", Set.of("admin", "clinician"), STD, List.of(), false,
            "Theatre cases have no scheduled or actual start/end times, no session length and no cancelled status, so utilisation and cancellations cannot be computed."),
        new Report("controlled-substance-register", "Narcotics / controlled-substance register", "Registre des stupéfiants et substances contrôlées", Set.of("admin", "pharmacist"), STD, List.of(), false,
            "Stock items carry no controlled-substance schedule or flag, so dispensations of controlled substances cannot be told apart from other dispensations."),
        new Report("stock-valuation", "Stock valuation", "Valorisation du stock", Set.of("admin", "pharmacist"), STD, List.of(), false,
            "Stock lots carry no unit cost, so the stock cannot be valued."),
        new Report("stock-abc-ven", "ABC / VEN analysis", "Analyse ABC / VEN", Set.of("admin", "pharmacist"), STD, List.of(), false,
            "ABC needs a unit cost per item and VEN needs a vital/essential/non-essential class per item; neither is recorded."),
        new Report("immunisation-coverage", "Immunisation coverage", "Couverture vaccinale", CLIN, STD, List.of(), false,
            "Coverage needs a target population (denominator) per antigen and area, which is not recorded; vaccination doses alone are not coverage."));

    public static Optional<Report> find(String id) { return ALL.stream().filter(r -> r.id().equals(id)).findFirst(); }

    public static Set<String> anyRole() {
        Set<String> s = new java.util.TreeSet<>();
        ALL.forEach(r -> s.addAll(r.roles()));
        return s;
    }

    /** Count columns flagged as patient counts with 1..min-1 become null and are listed as suppressed (zero is shown: it identifies nobody). */
    public static Row suppress(Report report, Map<String, Object> values, int minCellSize) {
        Map<String, Object> out = new LinkedHashMap<>(values);
        List<String> hidden = new ArrayList<>();
        for (Column col : report.columns()) {
            if (!col.patientCount()) continue;
            Object v = out.get(col.key());
            if (v instanceof Number num && num.longValue() > 0 && num.longValue() < minCellSize) { out.put(col.key(), null); hidden.add(col.key()); }
        }
        return new Row(out, List.copyOf(hidden));
    }

    public static String csv(Table t, boolean french) {
        StringBuilder s = new StringBuilder();
        List<Column> cols = t.report().columns();
        for (int i = 0; i < cols.size(); i++) s.append(i == 0 ? "" : ",").append(cell(french ? cols.get(i).labelFr() : cols.get(i).labelEn()));
        s.append("\r\n");
        for (Row r : t.rows()) {
            for (int i = 0; i < cols.size(); i++) {
                String k = cols.get(i).key();
                Object v = r.values().get(k);
                s.append(i == 0 ? "" : ",").append(r.suppressed().contains(k) ? "<" + t.minCellSize() : v == null ? "" : cell(String.valueOf(v)));
            }
            s.append("\r\n");
        }
        return s.toString();
    }

    /** RFC 4180 quoting plus a leading quote for cells a spreadsheet would run as a formula. */
    static String cell(String v) {
        String x = !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+(\\.\\d+)?") ? "'" + v : v;
        return x.contains(",") || x.contains("\"") || x.contains("\n") || x.contains("\r") ? "\"" + x.replace("\"", "\"\"") + "\"" : x;
    }
}
