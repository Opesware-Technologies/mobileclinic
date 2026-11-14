package com.opeshealth.governance.domain;

import java.time.Instant;
import java.util.List;

/** Terminology concepts, the workflow-rule registry and change requests (ports addTerminologyConcept, toggleWorkflowRule, createChangeRequest; D42). */
public final class Governance {
    private Governance() {}

    public static class GovernanceValidationException extends RuntimeException {
        public GovernanceValidationException(String m) { super(m); }
    }

    private static void req(String v, String what) { if (v == null || v.isBlank()) throw new GovernanceValidationException(what + " is required"); }

    public enum Domain { DIAGNOSIS, LABORATORY, MEDICATION, PROCEDURE;
        public String db() { return name().toLowerCase(); }
        public static Domain fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum CodeSystem { ICD_10("ICD-10"), ICD_11("ICD-11"), SNOMED_CT("SNOMED-CT"), LOINC("LOINC"), ATC("ATC"), CENAME_EML("CENAME-EML");
        private final String label;
        CodeSystem(String label) { this.label = label; }
        public String db() { return label; }
        public static CodeSystem fromDb(String s) {
            for (CodeSystem c : values()) if (c.label.equals(s)) return c;
            throw new IllegalArgumentException("unknown code system");
        }
    }

    public enum Equivalence { EXACT, NARROWER, WIDER, RELATED;
        public String db() { return name().toLowerCase(); }
        public static Equivalence fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Mapping(CodeSystem system, String code, String display, Equivalence equivalence) {
        public Mapping {
            if (system == null || equivalence == null) throw new GovernanceValidationException("mapping system and equivalence are required");
            req(code, "mapping code");
        }
    }

    public record Concept(String id, Domain domain, String primaryCode, CodeSystem primarySystem, String displayEn, String displayFr, String minsanteCategory, boolean active, List<Mapping> mappings,
                          String createdByActor, Instant createdAt, long version) {
        public Concept {
            if (domain == null || primarySystem == null) throw new GovernanceValidationException("domain and primary system are required");
            req(primaryCode, "primary code"); req(displayEn, "English display"); req(displayFr, "French display"); req(minsanteCategory, "MINSANTE category");
            mappings = mappings == null ? List.of() : List.copyOf(mappings);
        }
    }

    public record Rule(String id, String ruleCode, String nameEn, String nameFr, int moduleNumber, String triggerEvent, String conditionExpression, String actionType, String actionTarget,
                       boolean enabled, Instant lastTriggeredAt, long triggerCount, String createdByActor, Instant createdAt, long version) {
        public Rule {
            req(ruleCode, "rule code"); req(nameEn, "English name"); req(nameFr, "French name"); req(triggerEvent, "trigger event"); req(conditionExpression, "condition"); req(actionType, "action type"); req(actionTarget, "action target");
        }

        public Rule toggled() {
            return new Rule(id, ruleCode, nameEn, nameFr, moduleNumber, triggerEvent, conditionExpression, actionType, actionTarget, !enabled, lastTriggeredAt, triggerCount, createdByActor, createdAt, version);
        }
    }

    public enum CrStatus { DRAFT, PENDING_APPROVAL, APPROVED_DEPLOYED, ROLLED_BACK;
        public String db() { return name().toLowerCase(); }
        public static CrStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record ChangeRequest(String id, String crNumber, String title, String waveOrPhase, List<Integer> modulesAffected, boolean additiveOnlyVerified, String backupSnapshotId, String featureFlagKey,
                                String pilotTenantId, String rollbackPlan, CrStatus status, String requestedByActor, String approvedByActor, Instant deployedAt, Instant createdAt, long version) {
        public ChangeRequest {
            req(title, "title"); req(waveOrPhase, "wave or phase"); req(rollbackPlan, "rollback plan");
            if (status == null) status = CrStatus.DRAFT;
            modulesAffected = modulesAffected == null ? List.of() : List.copyOf(modulesAffected);
        }

        /**
         * TypeScript stamped deployedAt at creation and let the caller choose any status (a request could be created already 'approved_deployed'). Here a request starts as draft or
         * pending approval; draft -> pending_approval is a submission; pending_approval -> approved_deployed needs an approver DIFFERENT from the requester and stamps the time;
         * approved_deployed -> rolled_back is recorded by anyone with write access. No other transition exists.
         */
        public ChangeRequest transition(CrStatus to, String actor, Instant now) {
            if (status == CrStatus.DRAFT && to == CrStatus.PENDING_APPROVAL) return copy(to, approvedByActor, deployedAt);
            if (status == CrStatus.PENDING_APPROVAL && to == CrStatus.APPROVED_DEPLOYED) {
                if (actor.equals(requestedByActor)) throw new GovernanceValidationException("a change request cannot be approved by its requester");
                if (!additiveOnlyVerified) throw new GovernanceValidationException("additive-only verification is required before approval");
                return copy(to, actor, now);
            }
            if (status == CrStatus.APPROVED_DEPLOYED && to == CrStatus.ROLLED_BACK) return copy(to, approvedByActor, deployedAt);
            throw new GovernanceValidationException("cannot move from " + status.db() + " to " + to.db());
        }

        private ChangeRequest copy(CrStatus s, String approver, Instant deployed) {
            return new ChangeRequest(id, crNumber, title, waveOrPhase, modulesAffected, additiveOnlyVerified, backupSnapshotId, featureFlagKey, pilotTenantId, rollbackPlan, s, requestedByActor, approver, deployed, createdAt, version);
        }
    }
}
