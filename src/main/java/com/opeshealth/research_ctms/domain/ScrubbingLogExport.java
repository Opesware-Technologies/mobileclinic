package com.opeshealth.research_ctms.domain;

import com.opeshealth.research_ctms.domain.ScrubbingLogs.Entry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** CSV/JSON export of the non-sensitive scrubbing ledger. Parity with offlineSqlEngine.exportScrubbingLogsCsv/Json (D1612). The export carries no PHI: only ledger metadata. */
public final class ScrubbingLogExport {
    private ScrubbingLogExport() {}

    private static final String HEADER = "logId,timestampUtc,operationType,selectedCategory,categoryLabel,outputFormat,recordCount,piiFieldsScrubbedCount,complianceStandard,schemaValidationStatus,zeroPhiAttested,certificateDigestShort,rulesApplied";

    /** JavaScript toISOString: always millisecond precision. */
    static String iso(Instant t) { return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(java.time.ZoneOffset.UTC).format(t); }

    static String esc(String s) {
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    /** Spreadsheet formula injection guard (the TypeScript lacks it): cells starting with = + - @ are prefixed with a quote only when the value is free text. */
    static String safe(String s) {
        return !s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 ? "'" + s : s;
    }

    public static String csv(List<Entry> logs) {
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        for (Entry l : logs) {
            lines.add(String.join(",", esc(l.logId()), esc(iso(l.occurredAt())), esc(l.operation().name()), esc(l.category().db()), esc(safe(l.categoryLabel())), esc(l.format().name()), Long.toString(l.recordCount()),
                    Long.toString(l.piiFieldsScrubbedCount()), esc(safe(l.complianceStandard())), esc(l.validation().name()), Boolean.toString(l.zeroPhiAttested()), esc(l.certificateDigestShort()), esc(safe(String.join(" | ", l.rulesApplied())))));
        }
        return String.join("\n", lines);
    }

    public static String json(List<Entry> logs, Instant exportedAt) {
        StringBuilder b = new StringBuilder("{\n  \"ledgerType\": \"NON_SENSITIVE_SCRUBBING_AUDIT_LOG\",\n  \"exportedAt\": ").append(q(iso(exportedAt))).append(",\n  \"totalEntries\": ").append(logs.size())
                .append(",\n  \"containsPhiOrPii\": false,\n  \"entries\": [");
        for (int i = 0; i < logs.size(); i++) {
            Entry l = logs.get(i);
            b.append(i == 0 ? "\n" : ",\n").append("    {\"logId\": ").append(q(l.logId())).append(", \"timestamp\": ").append(q(iso(l.occurredAt()))).append(", \"operationType\": ").append(q(l.operation().name()))
                    .append(", \"selectedCategory\": ").append(q(l.category().db())).append(", \"categoryLabel\": ").append(q(l.categoryLabel())).append(", \"outputFormat\": ").append(q(l.format().db()))
                    .append(", \"recordCount\": ").append(l.recordCount()).append(", \"piiFieldsScrubbedCount\": ").append(l.piiFieldsScrubbedCount()).append(", \"complianceStandard\": ").append(q(l.complianceStandard()))
                    .append(", \"rulesApplied\": [");
            for (int j = 0; j < l.rulesApplied().size(); j++) b.append(j == 0 ? "" : ", ").append(q(l.rulesApplied().get(j)));
            b.append("], \"schemaValidationStatus\": ").append(q(l.validation().name())).append(", \"certificateDigestShort\": ").append(q(l.certificateDigestShort())).append(", \"zeroPhiAttested\": ").append(l.zeroPhiAttested()).append('}');
        }
        return b.append(logs.isEmpty() ? "]\n}" : "\n  ]\n}").toString();
    }

    private static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> b.append(c < 0x20 ? String.format("\\u%04x", (int) c) : String.valueOf(c));
            }
        }
        return b.append('"').toString();
    }
}
