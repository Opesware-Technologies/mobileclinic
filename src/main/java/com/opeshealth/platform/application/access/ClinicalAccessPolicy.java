package com.opeshealth.platform.application.access;

import com.opeshealth.platform.domain.TenantContext;
import java.util.Set;

/**
 * feat/rbac-tightening: the ONE reusable guard of clinical content. A caller holding one of the endpoint's routine clinical roles passes as before. An
 * {@code admin} (who no longer reads clinical content routinely) passes only while an active break-glass session for THAT patient exists, and every such
 * read is written to the sensitive-read log. Anyone else is refused.
 *
 * <p>Two stages, so the role check still runs before any header, body or record is read:
 * <ol>
 * <li>{@link #gate}: before anything is read. Routine role: {@link Access#ROUTINE}. Admin with at least one active session: {@link Access#BREAK_GLASS}
 * (the patient is not known yet). Otherwise {@link ClinicalAccessDeniedException}.</li>
 * <li>{@link #check}: after the record is loaded and its patient is known. No-op for routine access; for break-glass access the session must cover the
 * record's patient (else refused) and the read is logged (category {@code break_glass}).</li>
 * </ol>
 * Lists that are not scoped to one patient are refused to break-glass access ({@link #routineOnly}): a session opens one patient, never a list.
 */
public interface ClinicalAccessPolicy {
    String ADMIN = "admin";

    enum Access { ROUTINE, BREAK_GLASS }

    /** Stage 1, before reading anything. */
    Access gate(TenantContext ctx, Set<String> routineRoles);

    /**
     * Stage 1 with the module's own refusal for a caller who is neither a routine reader nor an admin (so a nurse, patient or partner still gets the
     * module's FORBIDDEN problem exactly as before); only the admin path answers with the break-glass problem.
     */
    default Access gate(TenantContext ctx, Set<String> routineRoles, java.util.function.Supplier<? extends RuntimeException> notPermitted) {
        if (ctx.roles().stream().noneMatch(routineRoles::contains) && !ctx.hasRole(ADMIN)) throw notPermitted.get();
        return gate(ctx, routineRoles);
    }

    /** routineOnly with the module's own refusal for a non-admin caller. */
    default void routineOnly(TenantContext ctx, Set<String> routineRoles, java.util.function.Supplier<? extends RuntimeException> notPermitted) {
        if (ctx.roles().stream().noneMatch(routineRoles::contains) && !ctx.hasRole(ADMIN)) throw notPermitted.get();
        routineOnly(ctx, routineRoles);
    }

    default Access require(TenantContext ctx, Set<String> routineRoles, java.util.function.Supplier<? extends RuntimeException> notPermitted, String patientId, String facilityId,
                           String recordKind, String recordId) {
        Access a = gate(ctx, routineRoles, notPermitted);
        check(ctx, a, patientId, facilityId, recordKind, recordId);
        return a;
    }

    /** Stage 2, after loading the record of {@code patientId}. {@code recordKind} is a short snake_case kind (e.g. {@code encounter}). */
    void check(TenantContext ctx, Access access, String patientId, String facilityId, String recordKind, String recordId);

    /** Both stages at once, for a route whose patient is in the path (e.g. {@code /patients/{patientId}/...}). */
    default Access require(TenantContext ctx, Set<String> routineRoles, String patientId, String facilityId, String recordKind, String recordId) {
        Access a = gate(ctx, routineRoles);
        check(ctx, a, patientId, facilityId, recordKind, recordId);
        return a;
    }

    /** A route a break-glass session never opens (a cross-patient list, or a clinical write): routine roles only. */
    default void routineOnly(TenantContext ctx, Set<String> routineRoles) {
        if (ctx.roles().stream().noneMatch(routineRoles::contains)) throw new ClinicalAccessDeniedException(ctx.hasRole(ADMIN)
                ? "clinical content: an admin reads one patient's record only through an active break-glass session, never a list or a write" : "role not permitted");
    }

    /** The policy before (or without) the break-glass store: routine roles only, an admin is always refused. The safe default of every service. */
    ClinicalAccessPolicy ROUTINE_ONLY = new ClinicalAccessPolicy() {
        @Override public Access gate(TenantContext ctx, Set<String> routineRoles) { routineOnly(ctx, routineRoles); return Access.ROUTINE; }
        @Override public void check(TenantContext ctx, Access access, String patientId, String facilityId, String recordKind, String recordId) {
            if (access != Access.ROUTINE) throw new ClinicalAccessDeniedException("no active break-glass session for this patient");
        }
    };
}
