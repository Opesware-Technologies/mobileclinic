package com.opeshealth.specialty_pack.application;

import com.opeshealth.specialty_pack.domain.SpecialtyPack.Assessment;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Checklist;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.RuleConfig;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Status;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of specialties.specialty_pack_assessment and specialty_pack_rule_config. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface SpecialtyPackRepository {
    record Page(List<Assessment> items, String nextCursor) {}

    void insert(String tenant, Assessment a);
    Optional<Assessment> find(String tenant, String module, String id, boolean forUpdate);
    boolean markReviewed(String tenant, Assessment next, long expectedVersion);
    Page page(String tenant, String module, String ruleCode, Status status, Set<String> facilities, String cursor, int limit);

    Optional<RuleConfig> findConfig(String tenant, String module, String ruleCode);
    List<RuleConfig> configs(String tenant, String module);
    /** Insert when expectedVersion is 0, otherwise update guarded by the version; false when the version no longer matches. */
    boolean saveConfig(String tenant, RuleConfig next, long expectedVersion);

    Optional<Checklist> findChecklist(String tenant, String code);
    List<Checklist> checklists(String tenant);
    /** Insert when expectedVersion is 0, otherwise update guarded by the version; false when the version no longer matches. */
    boolean saveChecklist(String tenant, Checklist next, long expectedVersion);
}
