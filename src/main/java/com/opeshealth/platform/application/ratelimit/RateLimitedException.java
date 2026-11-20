package com.opeshealth.platform.application.ratelimit;

/** A caller exceeded a rate limit: answered 429 problem+json with Retry-After by the platform ProblemAdvice. The message never names the key. */
public class RateLimitedException extends RuntimeException {
    private final String limiter;
    private final long retryAfterSeconds;

    public RateLimitedException(String limiter, long retryAfterSeconds) {
        super("rate limit exceeded; retry after " + Math.max(1, retryAfterSeconds) + " seconds");
        this.limiter = limiter; this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public String limiter() { return limiter; }
    public long retryAfterSeconds() { return retryAfterSeconds; }
}
