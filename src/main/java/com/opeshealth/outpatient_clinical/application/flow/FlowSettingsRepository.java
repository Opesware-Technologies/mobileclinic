package com.opeshealth.outpatient_clinical.application.flow;

import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting;
import java.util.List;
import java.util.Optional;

public interface FlowSettingsRepository {
    Optional<FlowSetting> find(String tenantId, FlowSetting.Key key);
    List<FlowSetting> all(String tenantId);
    /** Insert (expected 0) or update (expected = current version); false when the version moved. Writes the history row too. */
    boolean save(String tenantId, FlowSetting next, long expectedVersion);
}
