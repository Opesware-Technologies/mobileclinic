package com.opeshealth.orders_medication.application;

/** Port: a prescriber's display name ("Name, Title") or null when unknown. Called inside the tenant transaction. */
public interface PrescriberDirectory {
    String prescriberName(String tenantId, String prescriberId);

    PrescriberDirectory NONE = (t, id) -> null;
}
