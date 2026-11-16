package com.opeshealth.specialties.application.oncology;

import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Rule;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Term;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of module 28's clinic-imported reference sets and the staging / adverse-event records made under them. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface OncologyReferenceRepository {
    record RefSet(String id, String kind, String siteCode, String stagingSystem, String edition, String source, int rowCount, boolean active, String importedBy, Instant importedAt) {}

    record Staging(String id, String facilityId, String patientId, String referenceSetId, String stagingSystem, String edition, String siteCode, String basis, String t, String n, String m,
                   String stageGroup, String icdoTopography, String icdoMorphology, LocalDate stagedOn, String note, String recordedBy, Instant createdAt) {}

    record AdverseEvent(String id, String facilityId, String patientId, String referenceSetId, String edition, String termCode, String termName, int grade, LocalDate onsetDate, String note,
                        String recordedBy, Instant createdAt) {}

    void insertSet(String tenant, RefSet set);
    void deactivateOthers(String tenant, String kind, String siteCode, String stagingSystem);
    void insertRules(String tenant, String setId, List<Rule> rules);
    void insertTerms(String tenant, String setId, List<Term> terms);
    Optional<RefSet> findReference(String tenant, String id);
    List<RefSet> listSets(String tenant, String kind, int limit);
    List<Rule> rules(String tenant, String setId);
    Optional<Term> term(String tenant, String setId, String code);
    Page<Term> pageTerms(String tenant, String setId, String query, String cursor, int limit);

    void insertStaging(String tenant, Staging s);
    Optional<Staging> findStaging(String tenant, String id);
    Page<Staging> pageStaging(String tenant, String patientId, Set<String> facilities, String cursor, int limit);

    void insertAdverseEvent(String tenant, AdverseEvent e);
    Optional<AdverseEvent> findAdverseEvent(String tenant, String id);
    Page<AdverseEvent> pageAdverseEvents(String tenant, String patientId, Set<String> facilities, String cursor, int limit);
}
