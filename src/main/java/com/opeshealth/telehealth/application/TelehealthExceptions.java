package com.opeshealth.telehealth.application;

/** Exceptions of module 47; mapped to RFC 9457 problems by {@code TelehealthProblemAdvice}. */
public final class TelehealthExceptions {
    private TelehealthExceptions() {}

    /** The actor's role may not use this capability, or a join token is invalid / used / expired (maps to 403; the message never says which). */
    public static class Forbidden extends RuntimeException {
        public Forbidden(String m) { super(m); }
    }

    /** The request is valid but the session is in the wrong state (maps to 409). */
    public static class State extends RuntimeException {
        public State(String m) { super(m); }
    }
}
