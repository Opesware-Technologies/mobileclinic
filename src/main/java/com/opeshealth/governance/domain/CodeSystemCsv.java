package com.opeshealth.governance.domain;

import com.opeshealth.governance.domain.Governance.GovernanceValidationException;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal RFC 4180 reader for owner-supplied code-system files (module 90, D444). Handles quoted fields, doubled quotes, embedded delimiters/newlines and CRLF.
 * No code set is bundled with the platform: ICD-10, LOINC and ATC are licensed content the owner must supply.
 */
public final class CodeSystemCsv {
    private CodeSystemCsv() {}

    /** Parses all records; blank lines are skipped. A quote left open at end of input is an error. */
    public static List<List<String>> parse(String text, char delimiter, int maxRecords) {
        if (text == null) throw new GovernanceValidationException("the file content is required");
        if (delimiter == '"' || delimiter == '\n' || delimiter == '\r') throw new GovernanceValidationException("invalid delimiter");
        String in = text.startsWith("﻿") ? text.substring(1) : text;
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false, any = false;
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < in.length() && in.charAt(i + 1) == '"') { cur.append('"'); i++; } else quoted = false;
                } else cur.append(c);
                continue;
            }
            if (c == '"' && cur.length() == 0) { quoted = true; any = true; }
            else if (c == delimiter) { row.add(cur.toString()); cur.setLength(0); any = true; }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < in.length() && in.charAt(i + 1) == '\n') i++;
                if (any || cur.length() > 0) { row.add(cur.toString()); rows.add(row); if (rows.size() > maxRecords + 1) throw new GovernanceValidationException("the file has more than " + maxRecords + " rows"); }
                row = new ArrayList<>(); cur.setLength(0); any = false;
            } else { cur.append(c); any = true; }
        }
        if (quoted) throw new GovernanceValidationException("the file has an unterminated quoted field");
        if (any || cur.length() > 0) { row.add(cur.toString()); rows.add(row); }
        if (rows.size() > maxRecords + 1) throw new GovernanceValidationException("the file has more than " + maxRecords + " rows");
        return rows;
    }
}
