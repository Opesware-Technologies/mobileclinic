package com.opeshealth.patient_engagement.application.messaging;

import com.opeshealth.platform.domain.TenantContext;
import java.util.Map;

/**
 * Port: one in-app record type that can be QUOTED in a secure message (a typed reference only; the content is never copied into the message).
 * Each adapter lives in the OWNING module's infrastructure and calls that module's own read service AS THE CALLER, so the rules applied when a quoted
 * item is opened are exactly the rules of the source endpoint (role, facility scope, patient linkage / release state for the portal). Any exception from
 * the source read means "not cleared": the messaging service never interprets it further and never reveals why.
 */
public interface QuotedItemSource {
    /** Stable token, e.g. {@code lab_result}. */
    String type();

    /** Generic, non-sensitive label stored with the reference (e.g. "Lab result"). Never a test name, drug, amount or patient name. */
    String label();

    /** Feature flag of the source module's endpoint (the item is not cleared while that module is off for the tenant); null when none. */
    String flag();

    /** Staff read through the source module's service as {@code ctx}. Throws when the caller may not read it (or it does not exist). */
    Item read(TenantContext ctx, String id);

    /** Patient-portal read of the caller's OWN released item through the source module's portal service; throws when not permitted. Default: not available to patients. */
    default Item readAsPatient(TenantContext ctx, String patientId, String id) { throw new UnsupportedOperationException("not available in the portal"); }

    /** Whether {@link #readAsPatient} is implemented. */
    default boolean patientReadable() { return false; }

    /**
     * What the source returned, already limited to the fields its endpoint shows. {@code version} is the record's current version token (null when the source has
     * none); {@code patientId}/{@code facilityId} drive the sensitive-read audit.
     */
    record Item(String id, String version, String patientId, String facilityId, String title, Map<String, Object> content) {}

    /** Staff read as the caller. */
    @FunctionalInterface interface StaffRead { Item read(TenantContext ctx, String id); }
    /** Portal read of the caller's own linked patient. */
    @FunctionalInterface interface PatientRead { Item read(TenantContext ctx, String patientId, String id); }

    /** Builds a source; {@code patient} may be null (not quotable / not openable in the portal). */
    static QuotedItemSource of(String type, String label, String flag, StaffRead staff, PatientRead patient) {
        return new QuotedItemSource() {
            public String type() { return type; }
            public String label() { return label; }
            public String flag() { return flag; }
            public Item read(TenantContext ctx, String id) { if (staff == null) throw new UnsupportedOperationException(); return staff.read(ctx, id); }
            public Item readAsPatient(TenantContext ctx, String patientId, String id) { if (patient == null) throw new UnsupportedOperationException(); return patient.read(ctx, patientId, id); }
            public boolean patientReadable() { return patient != null; }
        };
    }

    /** Insertion-ordered map without nulls (sources build their whitelisted content with it). */
    static Map<String, Object> fields(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1] instanceof Enum<?> e ? e.name() : kv[i + 1] instanceof java.time.temporal.Temporal t ? t.toString() : kv[i + 1]);
        return m;
    }

    /** Splits a composite id "patientId:recordId" (vitals points and progress notes are read per patient by their source). */
    static String[] pair(String id) {
        int k = id == null ? -1 : id.indexOf(':');
        if (k <= 0 || k == id.length() - 1) throw new IllegalArgumentException("composite id");
        return new String[] {id.substring(0, k), id.substring(k + 1)};
    }
}
