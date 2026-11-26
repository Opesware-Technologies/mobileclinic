package com.opeshealth.revenue_cycle.application;

import java.util.ArrayList;
import java.util.List;

/** Minimal RFC 4180 reader for the catalogue import (quoted fields, doubled quotes, CRLF). Header row required: kind,code,name,tariffCode[,active]. */
public final class CatalogueCsv {
    private CatalogueCsv() {}

    public static List<CatalogueService.ImportRow> parse(String csv) {
        List<List<String>> rows = rows(csv);
        if (rows.isEmpty()) throw new IllegalArgumentException("empty csv");
        List<String> header = rows.get(0).stream().map(h -> h.trim().toLowerCase()).toList();
        int kind = header.indexOf("kind"), code = header.indexOf("code"), name = header.indexOf("name"), tariff = header.indexOf("tariffcode"), active = header.indexOf("active");
        if (kind < 0 || code < 0 || name < 0) throw new IllegalArgumentException("csv header must contain kind, code and name");
        List<CatalogueService.ImportRow> out = new ArrayList<>();
        for (int r = 1; r < rows.size(); r++) {
            List<String> f = rows.get(r);
            if (f.size() == 1 && f.get(0).isBlank()) continue;
            out.add(new CatalogueService.ImportRow(cell(f, kind), cell(f, code), cell(f, name), tariff < 0 ? null : cell(f, tariff), active < 0 || cell(f, active) == null ? null : Boolean.parseBoolean(cell(f, active).trim())));
        }
        return out;
    }

    private static String cell(List<String> f, int i) { return i < f.size() ? f.get(i) : null; }

    public static List<List<String>> rows(String s) {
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
