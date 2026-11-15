package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.domain.PlatformPricing.Price;
import java.util.ArrayList;
import java.util.List;

/**
 * The platform price list as CSV (D856). One header row, then one row per price VERSION:
 * {@code tenantId,kind,code,unit,amount,currency,effectiveFrom,active,note}. A blank tenantId is a catalogue row; a filled one is a per-tenant override (note = the reason).
 * Minimal RFC 4180 reader/writer (quoted fields, doubled quotes, CRLF).
 */
public final class PlatformPriceCsv {
    private PlatformPriceCsv() {}

    public static final String HEADER = "tenantId,kind,code,unit,amount,currency,effectiveFrom,active,note";
    public static final int MAX_ROWS = 2000;

    /** A raw row of the file: 1-based data row number and the cells by header name (missing = null). */
    public record Row(int number, String tenantId, String kind, String code, String unit, String amount, String currency, String effectiveFrom, String active, String note) {}

    public static String write(List<Price> prices) {
        StringBuilder sb = new StringBuilder(HEADER).append("\r\n");
        for (Price p : prices) {
            sb.append(esc(p.tenantId())).append(',').append(esc(p.kind())).append(',').append(esc(p.code())).append(',').append(esc(p.unit())).append(',').append(p.amount()).append(',')
                    .append(esc(p.currency())).append(',').append(p.effectiveFrom()).append(',').append(p.active()).append(',').append(esc(p.note())).append("\r\n");
        }
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) return "";
        String v = s.length() > 0 && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?[0-9]+") ? "'" + s : s;   // spreadsheet formula injection guard on text cells
        return v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    public static List<Row> parse(String csv) {
        if (csv == null || csv.isBlank()) throw new IllegalArgumentException("csv is required");
        List<List<String>> rows = rows(csv);
        if (rows.isEmpty()) throw new IllegalArgumentException("empty csv");
        List<String> h = rows.get(0).stream().map(x -> x.trim().toLowerCase()).toList();
        for (String need : new String[] {"kind", "code", "unit", "amount", "currency", "effectivefrom"})
            if (!h.contains(need)) throw new IllegalArgumentException("csv header must contain kind, code, unit, amount, currency and effectiveFrom");
        int t = h.indexOf("tenantid"), k = h.indexOf("kind"), c = h.indexOf("code"), u = h.indexOf("unit"), a = h.indexOf("amount"), cur = h.indexOf("currency"), e = h.indexOf("effectivefrom"),
                act = h.indexOf("active"), n = h.indexOf("note");
        List<Row> out = new ArrayList<>();
        int num = 0;
        for (int r = 1; r < rows.size(); r++) {
            List<String> f = rows.get(r);
            if (f.stream().allMatch(String::isBlank)) continue;
            num++;
            if (num > MAX_ROWS) throw new IllegalArgumentException("at most " + MAX_ROWS + " rows per file");
            out.add(new Row(num, cell(f, t), cell(f, k), cell(f, c), cell(f, u), cell(f, a), cell(f, cur), cell(f, e), cell(f, act), cell(f, n)));
        }
        return out;
    }

    private static String cell(List<String> f, int i) { return i < 0 || i >= f.size() ? null : f.get(i); }

    static List<List<String>> rows(String s) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (q) {
                if (c == '"') { if (i + 1 < s.length() && s.charAt(i + 1) == '"') { cur.append('"'); i++; } else q = false; }
                else cur.append(c);
            } else if (c == '"') q = true;
            else if (c == ',') { row.add(cur.toString()); cur.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') i++;
                row.add(cur.toString()); cur.setLength(0); rows.add(row); row = new ArrayList<>();
            } else cur.append(c);
        }
        if (q) throw new IllegalArgumentException("unterminated quote in csv");
        if (cur.length() > 0 || !row.isEmpty()) { row.add(cur.toString()); rows.add(row); }
        return rows;
    }
}
