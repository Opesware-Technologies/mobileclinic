package com.opeshealth.device_interop.domain;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * HL7 Version 2.5.1 (ANSI/HL7 V2.5.1-2007) unsolicited observation result message ORU^R01 (chapter 7, "Observation Reporting").
 * Pure parser: segment separator CR (chapter 2.5.3; LF and CRLF are tolerated), encoding characters read from MSH-1/MSH-2 (chapter 2.7),
 * escape sequences \F\ \S\ \T\ \R\ \E\ \Xhh..\ decoded (chapter 2.7.1). Segments used: MSH, PID (PID-3), OBR (OBR-2, OBR-3), SPM (SPM-30 accession ID), OBX.
 * Accession precedence: SPM-30, then OBR-3 (filler order number), then OBR-2 (placer order number). All other segments are accepted and ignored.
 */
public final class Hl7v2OruParser {
    public static final int MAX_OBX = 2000;
    private static final DateTimeFormatter DT_FULL = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private Hl7v2OruParser() {}

    private record Enc(char field, char comp, char rep, char esc, char sub) {}

    public static ParsedLabMessage parse(String raw) {
        if (raw == null || raw.isBlank()) throw new InterfaceParseException("empty HL7 message");
        String text = raw.startsWith("\u000b") ? raw.substring(1) : raw;          // MLLP start block is tolerated (HL7 v2.5.1 appendix C)
        text = text.replace("\u001c", "");
        List<String> segs = new ArrayList<>();
        for (String s : text.split("\r\n|\r|\n")) if (!s.isBlank()) segs.add(s);
        if (segs.isEmpty() || !segs.get(0).startsWith("MSH") || segs.get(0).length() < 8) throw new InterfaceParseException("first segment must be MSH");
        String msh = segs.get(0);
        char fs = msh.charAt(3);
        String[] m = msh.split(java.util.regex.Pattern.quote(String.valueOf(fs)), -1);
        // MSH-1 is the field separator itself, so MSH-n is m[n-1]
        if (m.length < 12 || m[1].length() < 4) throw new InterfaceParseException("MSH needs encoding characters (MSH-2) and a version (MSH-12)");
        Enc enc = new Enc(fs, m[1].charAt(0), m[1].charAt(1), m[1].charAt(2), m[1].charAt(3));
        String[] type = comps(m[8], enc);
        if (type.length < 2 || !"ORU".equals(type[0]) || !"R01".equals(type[1])) throw new InterfaceParseException("MSH-9 must be ORU^R01");
        String version = comps(m[11], enc)[0];
        if (!version.startsWith("2.5")) throw new InterfaceParseException("MSH-12 version must be 2.5 or 2.5.1, got " + clip(version));
        String control = m[9].isBlank() ? null : unescape(m[9], enc);
        String sender = m.length > 3 ? join(comps(m[2], enc), m.length > 3 ? comps(m[3], enc) : new String[0]) : null;

        List<ParsedLabMessage.Order> orders = new ArrayList<>();
        List<String> patientIds = List.of();
        String accession = null, source = null, spm = null;
        List<ParsedLabMessage.Result> results = null;
        int obx = 0;
        for (int i = 1; i < segs.size(); i++) {
            String seg = segs.get(i);
            String id = seg.length() >= 3 ? seg.substring(0, 3) : seg;
            String[] f = seg.split(java.util.regex.Pattern.quote(String.valueOf(fs)), -1);
            switch (id) {
                case "PID" -> {
                    flush(orders, accession, source, patientIds, results);
                    results = null; accession = null; source = null; spm = null;
                    patientIds = patientIds(f, enc);
                }
                case "OBR" -> {
                    flush(orders, accession, source, patientIds, results);
                    results = new ArrayList<>();
                    String filler = comps(at(f, 3), enc)[0], placer = comps(at(f, 2), enc)[0];
                    if (!filler.isBlank()) { accession = unescape(filler, enc); source = "OBR-3"; }
                    else if (!placer.isBlank()) { accession = unescape(placer, enc); source = "OBR-2"; }
                    else { accession = null; source = null; }
                    spm = null;
                }
                case "SPM" -> {
                    String acc = comps(at(f, 30), enc)[0];     // SPM-30 Accession ID (EI)
                    if (!acc.isBlank()) { accession = unescape(acc, enc); source = "SPM-30"; }
                }
                case "OBX" -> {
                    if (results == null) throw new InterfaceParseException("OBX at segment " + (i + 1) + " has no preceding OBR");
                    if (++obx > MAX_OBX) throw new InterfaceParseException("more than " + MAX_OBX + " OBX segments");
                    results.add(obx(f, enc, i + 1));
                }
                default -> { }
            }
        }
        flush(orders, accession, source, patientIds, results);
        if (obx == 0) throw new InterfaceParseException("an ORU^R01 result message needs at least one OBX");
        return new ParsedLabMessage(ParsedLabMessage.HL7V2, version, control, sender, orders);
    }

    private static void flush(List<ParsedLabMessage.Order> orders, String acc, String src, List<String> pids, List<ParsedLabMessage.Result> results) {
        if (results != null && !results.isEmpty()) orders.add(new ParsedLabMessage.Order(acc, src, pids, List.copyOf(results)));
        if (results != null) results.clear();
    }

    private static ParsedLabMessage.Result obx(String[] f, Enc enc, int n) {
        String type = at(f, 2);
        String[] ident = comps(at(f, 3), enc);
        if (ident.length == 0 || (ident[0].isBlank() && (ident.length < 2 || ident[1].isBlank()))) throw new InterfaceParseException("OBX-3 observation identifier is required (segment " + n + ")");
        String system = ident.length > 2 ? ident[2] : "";
        String name = ident.length > 1 && !ident[1].isBlank() ? unescape(ident[1], enc) : unescape(ident[0], enc);
        String value = value(type, at(f, 5), enc);
        String[] unit = comps(at(f, 6), enc);
        String flag = at(f, 8).isBlank() ? null : unescape(split(at(f, 8), enc.rep())[0], enc);
        String status = at(f, 11).isBlank() ? null : at(f, 11).trim();
        return new ParsedLabMessage.Result(unescape(ident[0], enc), system.isBlank() ? null : system, name, type.isBlank() ? null : type, value, unit.length == 0 ? "" : unescape(unit[0], enc),
                unescape(at(f, 7), enc), flag, status, ts(at(f, 14)));
    }

    /** NM/ST/TX/FT/ID/IS as is; SN (structured numeric: comparator^num^separator^num) joined; CE/CWE: the text component, else the identifier. */
    private static String value(String type, String raw, Enc enc) {
        String[] c = comps(raw, enc);
        return switch (type) {
            case "SN" -> {
                StringBuilder sb = new StringBuilder();
                for (String p : c) sb.append(unescape(p, enc));
                yield sb.toString();
            }
            case "CE", "CWE" -> c.length > 1 && !c[1].isBlank() ? unescape(c[1], enc) : c.length > 0 ? unescape(c[0], enc) : "";
            default -> unescape(split(raw, enc.rep())[0], enc);
        };
    }

    public static boolean supportedValueType(String t) { return t != null && List.of("NM", "SN", "ST", "TX", "FT", "CE", "CWE", "ID", "IS").contains(t); }

    private static List<String> patientIds(String[] f, Enc enc) {
        List<String> ids = new ArrayList<>();
        for (String rep : split(at(f, 3), enc.rep())) {
            String id = comps(rep, enc)[0];
            if (!id.isBlank()) ids.add(unescape(id, enc));
        }
        return List.copyOf(ids);
    }

    /** HL7 TS/DTM: YYYY[MM[DD[HH[MM[SS[.S+]]]]]][+/-ZZZZ]; a date-only value is taken as 00:00 UTC; a value without zone is UTC. Unparseable => null. */
    static Instant ts(String v) {
        if (v == null || v.isBlank()) return null;
        try {
            String s = v.trim();
            ZoneOffset off = ZoneOffset.UTC;
            int z = Math.max(s.indexOf('+'), s.indexOf('-'));
            if (z > 0) {
                String zs = s.substring(z);
                s = s.substring(0, z);
                if (zs.length() == 5) off = ZoneOffset.ofHoursMinutes(Integer.parseInt(zs.substring(1, 3)) * (zs.charAt(0) == '-' ? -1 : 1), Integer.parseInt(zs.substring(3, 5)) * (zs.charAt(0) == '-' ? -1 : 1));
            }
            int dot = s.indexOf('.');
            if (dot > 0) s = s.substring(0, dot);
            if (s.length() < 8 || s.length() > 14 || s.length() % 2 != 0) return null;
            String padded = (s + "00000000000000").substring(0, 14);
            return OffsetDateTime.of(LocalDateTime.parse(padded, DT_FULL), off).toInstant();
        } catch (RuntimeException e) { return null; }
    }

    static String unescape(String s, Enc enc) {
        if (s == null || s.indexOf(enc.esc()) < 0) return s == null ? "" : s;
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != enc.esc()) { out.append(c); i++; continue; }
            int end = s.indexOf(enc.esc(), i + 1);
            if (end < 0) { out.append(s.substring(i)); break; }
            String code = s.substring(i + 1, end);
            switch (code.isEmpty() ? " " : code.substring(0, 1)) {
                case "F" -> out.append(enc.field());
                case "S" -> out.append(enc.comp());
                case "T" -> out.append(enc.sub());
                case "R" -> out.append(enc.rep());
                case "E" -> out.append(enc.esc());
                case "X" -> { try { for (int k = 1; k + 1 < code.length(); k += 2) out.append((char) Integer.parseInt(code.substring(k, k + 2), 16)); } catch (NumberFormatException e) { /* dropped */ } }
                default -> { }      // highlighting (\H\ \N\), locked/ formatting (\.br\) and other sequences carry no data
            }
            i = end + 1;
        }
        return out.toString();
    }

    private static String at(String[] f, int n) { return n < f.length ? f[n] : ""; }
    private static String[] comps(String f, Enc enc) { return split(f, enc.comp()); }
    private static String[] split(String s, char sep) { return s == null ? new String[] {""} : s.split(java.util.regex.Pattern.quote(String.valueOf(sep)), -1); }
    private static String join(String[] a, String[] b) { return (a.length > 0 ? a[0] : "") + (b.length > 0 && !b[0].isBlank() ? "@" + b[0] : ""); }
    private static String clip(String s) { return s.length() > 20 ? s.substring(0, 20) : s; }
}
