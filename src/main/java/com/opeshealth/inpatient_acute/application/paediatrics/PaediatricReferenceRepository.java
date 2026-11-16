package com.opeshealth.inpatient_acute.application.paediatrics;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port of module 24's clinic-imported reference sets. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface PaediatricReferenceRepository {
    /** {@code payload} is the imported rows as JSON text; it is null in listings. */
    record RefSet(String id, String kind, String indicator, String sex, String ageUnit, boolean tailAdjustment, String source, String versionLabel, int rowCount, boolean active, String importedBy,
                  Instant importedAt, String payload) {}

    void insert(String tenant, RefSet set);

    /** Makes every other active set of the same kind (and indicator and sex for growth) inactive; call before inserting the new active one. */
    void deactivateOthers(String tenant, String kind, String indicator, String sex);

    Optional<RefSet> findSet(String tenant, String id);

    Optional<RefSet> active(String tenant, String kind, String indicator, String sex);

    List<RefSet> list(String tenant, String kind, int limit);
}
