package com.opeshealth.governance.application;

import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Governance.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). Saves are optimistic (version) and bump it; false = mismatch. */
public interface GovernanceRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    // forms
    boolean formCodeExists(String tenantId, String code);
    void insertForm(String tenantId, Forms.Template t);
    Optional<Forms.Template> findForm(String tenantId, String id, boolean forUpdate);
    boolean saveFormHead(String tenantId, Forms.Template before, int newCurrentVersion, Forms.Status status);
    void insertFormVersion(String tenantId, String formId, Forms.Version v);
    Optional<Forms.Version> findFormVersion(String tenantId, String formId, int version);
    List<Forms.Version> formVersions(String tenantId, String formId);
    Page<Forms.Template> forms(String tenantId, Forms.Status status, String cursor, int limit);
    void insertSubmission(String tenantId, Forms.Submission s);
    Optional<Forms.Submission> findSubmission(String tenantId, String id);
    Page<Forms.Submission> submissions(String tenantId, String formId, String patientId, Set<String> facilityScope, String cursor, int limit);

    // terminology
    boolean conceptExists(String tenantId, CodeSystem system, String code);
    void insertConcept(String tenantId, Concept c);
    Optional<Concept> findConcept(String tenantId, String id);
    Page<Concept> concepts(String tenantId, Domain domain, CodeSystem system, String q, String cursor, int limit);

    // workflow rules
    boolean ruleCodeExists(String tenantId, String code);
    void insertRule(String tenantId, Rule r);
    Optional<Rule> findRule(String tenantId, String id, boolean forUpdate);
    boolean saveRule(String tenantId, Rule before, Rule after);
    Page<Rule> rules(String tenantId, Boolean enabled, String cursor, int limit);

    // change requests
    long nextSequence(String tenantId, String name, int year, long start);
    /** Raises the counter so the next generated number is at least {@code nextValue} (never lowers it); migration only. */
    void ensureSequenceAtLeast(String tenantId, String name, int year, long nextValue);
    boolean changeNumberTaken(String tenantId, String crNumber);
    void insertChange(String tenantId, ChangeRequest c);
    Optional<ChangeRequest> findChange(String tenantId, String id, boolean forUpdate);
    boolean saveChange(String tenantId, ChangeRequest before, ChangeRequest after);
    Page<ChangeRequest> changes(String tenantId, CrStatus status, String cursor, int limit);
}
