package com.opeshealth.platform.application;

/** The tenant's plan limit for {@code resource} is reached (RFC 9457 409 problem, mapped in the platform ProblemAdvice). */
public class EntitlementExceededException extends RuntimeException {
    private final String resource;
    private final long limit;
    private final long current;

    public EntitlementExceededException(String resource, long limit, long current) {
        super("plan limit reached for " + resource + ": " + current + " of " + limit + " in use");
        this.resource = resource; this.limit = limit; this.current = current;
    }

    public String resource() { return resource; }
    public long limit() { return limit; }
    public long current() { return current; }
}
