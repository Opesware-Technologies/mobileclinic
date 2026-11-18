package com.opeshealth.outpatient_clinical.application.flow;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.platform.domain.TenantContext;

/** Event helper: ids and statuses only, never reasons, notes or free text (no PHI leaves the module). */
final class FlowEvents {
    private FlowEvents() {}

    static void publish(OutpatientEvents events, TenantContext ctx, String facilityId, String id, String aggregate, String what, String... kv) {
        StringBuilder j = new StringBuilder("{\"id\":\"").append(esc(id)).append('"');
        for (int i = 0; i + 1 < kv.length; i += 2) j.append(",\"").append(kv[i]).append("\":").append(kv[i + 1] == null ? "null" : "\"" + esc(kv[i + 1]) + "\"");
        events.publish(ctx, facilityId, id, aggregate, "outpatient_clinical." + aggregate + "." + what, j.append('}').toString());
    }

    private static String esc(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\""); }
}
