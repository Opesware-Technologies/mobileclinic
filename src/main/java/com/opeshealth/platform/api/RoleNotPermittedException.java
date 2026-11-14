package com.opeshealth.platform.api;

/** D292: the verified token carries none of the roles a generic route requires (mapped to a 403 problem by {@link ProblemAdvice}). */
public class RoleNotPermittedException extends RuntimeException {
    public RoleNotPermittedException() { super("role not permitted"); }
}
