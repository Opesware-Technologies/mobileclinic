package com.opeshealth.master_catalogue.application;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads an uploaded table (CSV text or the FIRST worksheet of an .xlsx sent as base64) into rows of strings, row 0 = header. No new dependency: an .xlsx is a
 * zip of XML parts; this reads xl/sharedStrings.xml and the lowest-numbered xl/worksheets/sheetN.xml with StAX (DTDs and external entities disabled). Bounded:
 * at most {@link #MAX_BYTES} uploaded, {@link #MAX_PART_BYTES} uncompressed per part (zip-bomb guard), {@link #MAX_ROWS} data rows.
 */
public final class SpreadsheetRows {
    private SpreadsheetRows() {}

    public static final int MAX_BYTES = 2_500_000;
    public static final int MAX_PART_BYTES = 25_000_000;
    public static final int MAX_ROWS = 2000;

    public static List<List<String>> read(String csv, String xlsxBase64) {
        List<List<String>> rows;
        if (xlsxBase64 != null && !xlsxBase64.isBlank()) {
            byte[] bytes;
            try { bytes = Base64.getMimeDecoder().decode(xlsxBase64.replaceFirst("^data:[^,]*,", "")); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("xlsxBase64 is not base64"); }
            if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("file larger than " + MAX_BYTES + " bytes");
            rows = xlsx(bytes);
        } else if (csv != null && !csv.isBlank()) {
            if (csv.length() > MAX_BYTES) throw new IllegalArgumentException("file larger than " + MAX_BYTES + " characters");
            rows = com.opeshealth.revenue_cycle.application.CatalogueCsv.rows(csv.startsWith("﻿") ? csv.substring(1) : csv);
        } else throw new IllegalArgumentException("provide csv or xlsxBase64");
        List<List<String>> out = new ArrayList<>();
        for (List<String> r : rows) if (r.stream().anyMatch(c -> c != null && !c.isBlank())) out.add(r);
        if (out.isEmpty()) throw new IllegalArgumentException("empty file");
        if (out.size() - 1 > MAX_ROWS) throw new IllegalArgumentException("at most " + MAX_ROWS + " rows per import");
        return out;
    }

    /** Header lookup: lower case, accents and spaces removed; the first of {@code names} present wins; -1 when absent. */
    public static int column(List<String> header, String... names) {
        List<String> h = header.stream().map(SpreadsheetRows::headerKey).toList();
        for (String n : names) { int i = h.indexOf(headerKey(n)); if (i >= 0) return i; }
        return -1;
    }

    public static String cell(List<String> row, int i) {
        if (i < 0 || i >= row.size()) return null;
        String v = row.get(i);
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String headerKey(String s) {
        return com.opeshealth.master_catalogue.domain.MasterCatalogue.normalize(s).replace(" ", "");
    }

    static List<List<String>> xlsx(byte[] bytes) {
        Map<String, byte[]> parts = new HashMap<>();
        TreeMap<Integer, String> sheets = new TreeMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            int entries = 0;
            while ((e = zip.getNextEntry()) != null) {
                if (++entries > 500) throw new IllegalArgumentException("not a spreadsheet");
                String n = e.getName();
                var m = java.util.regex.Pattern.compile("xl/worksheets/sheet(\\d+)\\.xml").matcher(n);
                boolean sheet = m.matches();
                if (sheet) sheets.put(Integer.parseInt(m.group(1)), n);
                if (sheet || n.equals("xl/sharedStrings.xml")) parts.put(n, bounded(zip));
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("not a readable .xlsx file");
        }
        if (sheets.isEmpty()) throw new IllegalArgumentException("not a readable .xlsx file (no worksheet)");
        List<String> shared = parts.containsKey("xl/sharedStrings.xml") ? sharedStrings(parts.get("xl/sharedStrings.xml")) : List.of();
        return sheet(parts.get(sheets.firstEntry().getValue()), shared);
    }

    private static byte[] bounded(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_PART_BYTES) throw new IllegalArgumentException("spreadsheet too large once uncompressed");
        }
        return out.toByteArray();
    }

    private static XMLStreamReader xml(byte[] b) throws XMLStreamException {
        XMLInputFactory f = XMLInputFactory.newFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return f.createXMLStreamReader(new ByteArrayInputStream(b));
    }

    private static List<String> sharedStrings(byte[] b) {
        List<String> out = new ArrayList<>();
        try {
            XMLStreamReader r = xml(b);
            StringBuilder cur = null;
            boolean inT = false;
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    if (r.getLocalName().equals("si")) cur = new StringBuilder();
                    else if (r.getLocalName().equals("t")) inT = true;
                    else if (r.getLocalName().equals("rPh")) inT = false;   // phonetic runs are not cell text
                } else if (ev == XMLStreamConstants.CHARACTERS && inT && cur != null) cur.append(r.getText());
                else if (ev == XMLStreamConstants.END_ELEMENT) {
                    if (r.getLocalName().equals("t")) inT = false;
                    else if (r.getLocalName().equals("si")) { out.add(cur == null ? "" : cur.toString()); cur = null; }
                }
            }
        } catch (XMLStreamException e) { throw new IllegalArgumentException("not a readable .xlsx file"); }
        return out;
    }

    private static List<List<String>> sheet(byte[] b, List<String> shared) {
        List<List<String>> rows = new ArrayList<>();
        try {
            XMLStreamReader r = xml(b);
            List<String> row = null;
            String ref = null, type = null;
            StringBuilder val = null;
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    switch (r.getLocalName()) {
                        case "row" -> { row = new ArrayList<>(); if (rows.size() > MAX_ROWS + 1) throw new IllegalArgumentException("at most " + MAX_ROWS + " rows per import"); }
                        case "c" -> { ref = r.getAttributeValue(null, "r"); type = r.getAttributeValue(null, "t"); val = new StringBuilder(); }
                        case "v", "t" -> { if (val != null) val.append(r.getElementText()); }
                        default -> { }
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    if (r.getLocalName().equals("c") && row != null && val != null) {
                        int col = ref == null ? row.size() : colIndex(ref);
                        while (row.size() < col) row.add("");
                        String v = val.toString();
                        if ("s".equals(type)) { try { v = shared.get(Integer.parseInt(v.trim())); } catch (RuntimeException e) { v = ""; } }
                        else if (v.matches("-?\\d+\\.0+")) v = v.substring(0, v.indexOf('.'));
                        if (col < 200) row.add(v);
                        val = null;
                    } else if (r.getLocalName().equals("row") && row != null) { rows.add(row); row = null; }
                }
            }
        } catch (XMLStreamException e) { throw new IllegalArgumentException("not a readable .xlsx file"); }
        return rows;
    }

    private static int colIndex(String ref) {
        int c = 0;
        for (char ch : ref.toCharArray()) { if (ch < 'A' || ch > 'Z') break; c = c * 26 + (ch - 'A' + 1); }
        return Math.max(0, c - 1);
    }
}
