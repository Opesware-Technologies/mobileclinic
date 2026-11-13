package com.opeshealth.platform.application;

/** Thrown by an {@link EntitySyncHandler} (before writing anything) to reject a change with a client-visible reason. */
public class SyncRejectedException extends RuntimeException {
    public SyncRejectedException(String reason) { super(reason); }
}
