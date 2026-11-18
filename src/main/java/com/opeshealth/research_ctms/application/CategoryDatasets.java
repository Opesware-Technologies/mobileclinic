package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Port: the source of one de-identified research dataset (category + domain). A producer returns records that are ALREADY de-identified with the study salt (pseudonyms through {@code StudyPseudonymizer}); the engine
 * then enforces k-anonymity, small-cell suppression, the residual identifier scan and the row/size limits. A category without a Java data source has NO producer and is refused at submission
 * ({@link Unavailable}, 409 with a machine code), never approximated.
 */
public interface CategoryDatasets {
    /** {@code needles}: the direct identifiers of the source rows, which must not appear anywhere in the payload. {@code aggregateFields}: fields the engine counts over the RELEASED records (with small-cell suppression). */
    record Dataset(List<Map<String, Object>> records, List<String> csvColumns, Set<String> needles, long sourceCount, List<String> aggregateFields) {}

    interface Producer {
        /** @throws ExportEngineException with FORBIDDEN / INVALID when the source refuses. */
        Dataset produce(TenantContext ctx, Set<String> facilityIds, String studySalt, int maxRows);
    }

    /** Thrown at submission for a category/domain with no Java source: 409 (not 501, so a gateway never retries it as a server fault). */
    class Unavailable extends ExportEngineException {
        public Unavailable(String code, String message) { super(Kind.CONFLICT, code, message); }
    }

    /** The producer for the category and domain, or {@link Unavailable}. */
    Producer resolve(String category, String domain);

    /** The producer for a FHIR R4 Bundle export of the category and domain, or {@link Unavailable} (409 SOURCE_NOT_MODELLED) when no FHIR resource has a Java source for it. */
    default Producer resolveFhir(String category, String domain) {
        throw new Unavailable("SOURCE_NOT_MODELLED", "no FHIR resource has a Java source for this dataset");
    }
}
