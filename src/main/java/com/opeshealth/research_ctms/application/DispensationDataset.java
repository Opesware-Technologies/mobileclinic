package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.domain.PharmacyExports;
import com.opeshealth.research_ctms.domain.PharmacyExports.Source;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Export-engine producer over the stored pharmacy dispensations (research_ctms, FHIR-ingested), de-identified with the study salt through {@link PharmacyExports#deidentify}. Used by the FHIR R4 export only
 * (Patient + MedicationDispense). Released fields: study pseudonyms, 5-year age band, gender, facility region, ATC code, generic/medication name, quantity and unit, days supply, the ICD-10 indication code (a
 * k-anonymity quasi-identifier; NOT emitted in the bundle) and the dispensing quarter. The free-text indication description, the dosage text and the exact dispensing date are dropped.
 */
public class DispensationDataset implements CategoryDatasets.Producer {
    public static final List<String> COLUMNS = List.of("recordToken", "pseudonymPatientToken", "ageBand", "gender", "region", "atcCode", "genericName", "medicationName", "quantityDispensed", "unit", "durationDays",
            "indicationIcd10", "dispensationQuarter");

    private final TenantScopedTransactions tx;
    private final PharmacyExportRepository repo;
    private final Clock clock;

    public DispensationDataset(TenantScopedTransactions tx, PharmacyExportRepository repo, Clock clock) { this.tx = tx; this.repo = repo; this.clock = clock; }

    @Override
    public CategoryDatasets.Dataset produce(TenantContext ctx, Set<String> facilityIds, String studySalt, int maxRows) {
        for (String f : facilityIds) if (!ctx.canAccessFacility(f)) throw new ExportEngineException(ExportEngineException.Kind.FORBIDDEN, "FACILITY_FORBIDDEN", "facility not allowed");
        List<Source> src = tx.execute(ctx, () -> repo.dispensations(ctx.tenantId(), new TreeSet<>(facilityIds), maxRows + 1));
        LocalDate asOf = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        List<Map<String, Object>> records = new ArrayList<>();
        Set<String> needles = new LinkedHashSet<>();
        for (Source s : src) {
            if (!facilityIds.contains(s.facilityId())) continue;
            if (s.patientRef() != null && s.patientRef().trim().length() >= 3) needles.add(s.patientRef().trim());
            Map<String, Object> d = PharmacyExports.deidentify(s, studySalt, asOf);
            Map<String, Object> r = new LinkedHashMap<>();
            for (String c : COLUMNS) r.put(c, "region".equals(c) ? d.get("patientRegion") : d.get(c));
            records.add(r);
        }
        return new CategoryDatasets.Dataset(records, COLUMNS, needles, src.size(), List.of("ageBand", "gender", "region", "atcCode"));
    }
}
