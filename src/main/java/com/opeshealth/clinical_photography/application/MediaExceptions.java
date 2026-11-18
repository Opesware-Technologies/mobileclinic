package com.opeshealth.clinical_photography.application;

/** Exceptions of module 100; mapped to RFC 9457 problems by {@code MediaProblemAdvice}. */
public final class MediaExceptions {
    private MediaExceptions() {}

    /** Role not permitted (403). */
    public static class Forbidden extends RuntimeException { public Forbidden(String m) { super(m); } }

    /** Valid request, wrong state or failed integrity check (409). */
    public static class State extends RuntimeException { public State(String m) { super(m); } }

    /** No object-storage adapter is configured (503, fail closed). */
    public static class StorageUnavailable extends RuntimeException { public StorageUnavailable(String m) { super(m); } }
}
