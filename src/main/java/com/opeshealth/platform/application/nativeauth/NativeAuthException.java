package com.opeshealth.platform.application.nativeauth;

/**
 * A refusal of the public native sign-in API, rendered as RFC 9457 problem+json with a stable {@code code} the app switches on. Messages are generic on
 * purpose: they never say whether an account exists, which factor failed first or why an account is locked beyond "try later".
 */
public final class NativeAuthException extends RuntimeException {
    private final int status;
    private final String code;
    private final long retryAfterSeconds;

    public NativeAuthException(int status, String code, String detail, long retryAfterSeconds) {
        super(detail);
        this.status = status;
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public int status() { return status; }
    public String code() { return code; }
    public long retryAfterSeconds() { return retryAfterSeconds; }

    static NativeAuthException invalidRequest(String detail) { return new NativeAuthException(400, "invalid_request", detail, 0); }
    static NativeAuthException flowInvalid() { return new NativeAuthException(400, "flow_invalid", "This sign-in attempt has expired or was already used. Start again.", 0); }
    static NativeAuthException invalidCredentials() { return new NativeAuthException(401, "invalid_credentials", "The sign-in details are not correct.", 0); }
    static NativeAuthException invalidOtp() { return new NativeAuthException(401, "invalid_otp", "The verification code is not correct.", 0); }
    static NativeAuthException invalidGrant() { return new NativeAuthException(400, "invalid_grant", "The sign-in code is invalid or expired. Sign in again.", 0); }
    static NativeAuthException rateLimited(long wait) { return new NativeAuthException(429, "rate_limited", "Too many attempts. Try again later.", Math.max(1, wait)); }
    static NativeAuthException locked(long wait) { return new NativeAuthException(429, "locked", "Too many failed attempts. Try again later.", Math.max(1, wait)); }
    static NativeAuthException secondFactorRequired() {
        return new NativeAuthException(403, "second_factor_required", "Staff accounts need two-step verification. Set it up on the web sign-in page, then sign in again.", 0);
    }
    static NativeAuthException notPermitted() { return new NativeAuthException(403, "not_permitted", "This account cannot sign in to the app.", 0); }
    static NativeAuthException methodUnavailable() { return new NativeAuthException(403, "method_unavailable", "Passkey sign-in is not available. Sign in with your password.", 0); }
    static NativeAuthException unavailable() { return new NativeAuthException(503, "unavailable", "Sign-in is temporarily unavailable. Try again shortly.", 30); }
}
