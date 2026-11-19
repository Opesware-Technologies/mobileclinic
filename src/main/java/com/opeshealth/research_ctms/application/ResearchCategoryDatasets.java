package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.domain.DeidEngine;
import com.opeshealth.research_ctms.domain.DeidEngine.SourcePatient;
import com.opeshealth.research_ctms.domain.DeidPipelines.Age;
import com.opeshealth.research_ctms.domain.DeidPipelines.Geo;
import com.opeshealth.research_ctms.domain.StudyPseudonymizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which TypeScript research categories have a Java data source (exportResearchClinicalDataset in offlineSqlEngine.ts / the generators in clinicalDeidentifierService.ts):
 *
 * <ul>
 *   <li>{@code clinical_medicine_research} + {@code patients_cohort}: the patient cohort of the patient_access module (public API), de-identified with the study salt. Fields: subject pseudonym, 5-year age band
 *       (90+ clamped), gender, region. Allergies and chronic conditions are free text and are NOT exported.</li>
 *   <li>Every other domain of {@code clinical_medicine_research}, and {@code ai_machine_learning_training}: need clinical encounters with vitals and prescriptions, which have no Java source. Refused (409). The TypeScript
 *       filled missing vitals with constants (SBP 120, SpO2 98, ...) and invented outcomes; none of that is ported.</li>
 *   <li>{@code drug_betterment_pharmacology}, {@code epidemiological_surveillance}: pharmacy-dispensation datasets. Their de-identification and generators are a separate change (pharmacy exports); until an
 *       adapter registers them here they are refused (409, {@code PRODUCER_NOT_WIRED}).</li>
 *   <li>{@code health_economics_supply_chain}: needs unit costs (null unless configured) and payment-channel data (no Java source); the TypeScript invented a fixed 60/25/10/5 split. Refused (409).</li>
 * </ul>
 */
public class ResearchCategoryDatasets implements CategoryDatasets {
    public static final List<String> COHORT_COLUMNS = List.of("researchSubjectToken", "ageBand", "gender", "region");

    private final ExportService.ExportSource patients;
    private final Map<String, Producer> extra;
    private final Producer dispensations;

    /** {@code extra}: further producers keyed {@code category/domain} (the seam for the pharmacy datasets). */
    public ResearchCategoryDatasets(ExportService.ExportSource patients, Map<String, Producer> extra) { this(patients, extra, null); }

    /**
     * {@code dispensations}: the de-identified pharmacy dispensations (stored, FHIR-ingested), used ONLY for the FHIR R4 export (MedicationDispense); null when not wired. The tabular pharmacy categories are
     * still refused through {@link #resolve} (PRODUCER_NOT_WIRED): their datasets keep their own engine (pharmacy exports).
     */
    public ResearchCategoryDatasets(ExportService.ExportSource patients, Map<String, Producer> extra, Producer dispensations) {
        this.patients = patients;
        this.extra = extra == null ? Map.of() : Map.copyOf(extra);
        this.dispensations = dispensations;
    }

    /**
     * FHIR R4 Bundle export. Only resources with a Java source: {@code patients_cohort} of {@code clinical_medicine_research} (Patient) and {@code pharmacy_dispensations} of the clinical, pharmacology and
     * surveillance categories (Patient + MedicationDispense). Everything else (encounters, vitals, observations, costs, the AI-training set) is refused with 409 SOURCE_NOT_MODELLED.
     */
    @Override
    public Producer resolveFhir(String category, String domain) {
        if (!com.opeshealth.research_ctms.domain.CategoryExports.CATEGORIES.contains(category)) throw new ExportEngineException(ExportEngineException.Kind.INVALID, "UNKNOWN_CATEGORY", "unknown exportCategory");
        if ("clinical_medicine_research".equals(category) && "patients_cohort".equals(domain)) return this::cohort;
        if ("pharmacy_dispensations".equals(domain) && Set.of("clinical_medicine_research", "drug_betterment_pharmacology", "epidemiological_surveillance").contains(category)) {
            if (dispensations == null) throw new Unavailable("PRODUCER_NOT_WIRED", "the pharmacy dispensations are not wired to the export job engine");
            return dispensations;
        }
        throw new Unavailable("SOURCE_NOT_MODELLED", "a FHIR bundle can only be built from the patient cohort (Patient) or the pharmacy dispensations (Patient + MedicationDispense); '" + category + "/" + domain
                + "' needs resources (encounters, observations, costs) that have no Java source");
    }

    @Override
    public Producer resolve(String category, String domain) {
        Producer p = extra.get(category + "/" + domain);
        if (p != null) return p;
        return switch (category) {
            case "clinical_medicine_research" -> {
                if ("patients_cohort".equals(domain)) yield this::cohort;
                throw new Unavailable("SOURCE_NOT_MODELLED", "domain '" + domain + "' needs clinical encounters and vitals, which have no Java source yet; only domain 'patients_cohort' can be exported");
            }
            case "ai_machine_learning_training" -> throw new Unavailable("SOURCE_NOT_MODELLED", "the AI-training dataset needs clinical encounters, vitals and prescriptions, which have no Java source yet");
            case "drug_betterment_pharmacology", "epidemiological_surveillance" -> throw new Unavailable("PRODUCER_NOT_WIRED", "the pharmacy-dispensation datasets are not wired to the export job engine yet");
            case "health_economics_supply_chain" -> throw new Unavailable("SOURCE_NOT_MODELLED", "the health-economics dataset needs unit costs and payment-channel data, which have no Java source");
            default -> throw new ExportEngineException(ExportEngineException.Kind.INVALID, "UNKNOWN_CATEGORY", "unknown exportCategory");
        };
    }

    private Dataset cohort(TenantContext ctx, Set<String> facilityIds, String salt, int maxRows) {
        List<SourcePatient> src;
        try {
            src = patients.patients(ctx, facilityIds, maxRows + 1);
        } catch (ResearchException e) {
            throw new ExportEngineException(e.kind() == ResearchException.Kind.INVALID ? ExportEngineException.Kind.INVALID : ExportEngineException.Kind.FORBIDDEN, "SOURCE_REFUSED", "the patient source refused the request");
        }
        List<Map<String, Object>> records = new ArrayList<>();
        for (SourcePatient p : src) {
            if (!facilityIds.contains(p.facilityId())) continue;
            Map<String, Object> r = new LinkedHashMap<>();
            String age = DeidEngine.ageBand(p.ageYears(), Age.SAFE_HARBOR_5YR_90PLUS, true);
            String gender = p.gender() == null ? "unknown" : p.gender();
            String region = DeidEngine.geo(p.region(), Geo.REGION_ONLY);
            r.put("researchSubjectToken", StudyPseudonymizer.token("SUBJ", p.id(), salt));
            r.put("ageBand", age);
            r.put("gender", gender);
            r.put("region", region);
            records.add(r);
        }
        return new Dataset(records, COHORT_COLUMNS, DeidEngine.identifierNeedles(src), src.size(), List.of("ageBand", "gender", "region"));
    }
}
