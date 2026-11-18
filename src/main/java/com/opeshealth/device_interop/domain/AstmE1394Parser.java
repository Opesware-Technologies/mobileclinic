package com.opeshealth.device_interop.domain;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * ASTM E1394-97 "Standard Specification for Transferring Information Between Clinical Instruments and Computer Systems" (adopted as CLSI LIS02-A2).
 * Pure parser of the message level: records H (header), P (patient), O (order), R (result), C (comment, ignored), L (terminator), separated by CR.
 * Delimiters are read from the header (H.2: repeat, component, escape; the field delimiter is the character after H) as the standard requires.
 * The low-level transport frame of E1381 / CLSI LIS01-A2 (STX, frame number, text, ETX or ETB, two hex checksum characters, CR LF) is also accepted and its
 * checksum is VERIFIED (modulo-256 sum of the characters after STX up to and including ETX/ETB, two upper-case hexadecimal digits): a bad checksum is rejected.
 * Accession: O.3 (specimen ID), else O.4 (instrument specimen ID). Test code: R.3 component 4 (the manufacturer's local code), else component 1, else component 2.
 */
public final class AstmE1394Parser {
    public static final int MAX_RESULTS = 2000;
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private AstmE1394Parser() {}

    public static ParsedLabMessage parse(String raw) {
        if (raw == null || raw.isBlank()) throw new InterfaceParseException("empty ASTM message");
        String text = raw.indexOf('\u0002') >= 0 ? unframe(raw) : raw;
        List<String> recs = new ArrayList<>();
        for (String r : text.split("\r\n|\r|\n")) if (!r.isBlank()) recs.add(r);
        if (recs.isEmpty() || !recs.get(0).startsWith("H") || recs.get(0).length() < 5) throw new InterfaceParseException("first record must be the header H");
        String h = recs.get(0);
        char fd = h.charAt(1);
        String[] hf = h.split(Pattern.quote(String.valueOf(fd)), -1);
        if (hf.length < 2 || hf[1].length() < 3) throw new InterfaceParseException("H.2 must carry the repeat, component and escape delimiters");
        char rep = hf[1].charAt(0), comp = hf[1].charAt(1), esc = hf[1].charAt(2);
        String sender = comps(at(hf, 4), comp)[0];                   // H.5 sender name or ID
        String version = at(hf, 12).isBlank() ? null : at(hf, 12);   // H.13 version number
        String control = at(hf, 2).isBlank() ? null : at(hf, 2).trim();   // H.3 message control ID (idempotency per message id; pending verification)
        if (!recs.get(recs.size() - 1).startsWith("L")) throw new InterfaceParseException("message terminator record L is missing");

        List<ParsedLabMessage.Order> orders = new ArrayList<>();
        List<String> patientIds = List.of();
        String acc = null, src = null;
        List<ParsedLabMessage.Result> results = null;
        int n = 0;
        for (int i = 1; i < recs.size(); i++) {
            String rec = recs.get(i);
            String[] f = rec.split(Pattern.quote(String.valueOf(fd)), -1);
            // E1394: the record type is field 1, so field N is f[N-1]
            switch (f[0]) {
                case "P" -> {
                    flush(orders, acc, src, patientIds, results);
                    results = null; acc = null; src = null;
                    List<String> ids = new ArrayList<>();
                    for (int k : new int[] {3, 4}) { String v = unesc(comps(at(f, k - 1), comp)[0], fd, rep, comp, esc); if (!v.isBlank()) ids.add(v); }   // P.3 practice ID, P.4 laboratory ID
                    patientIds = List.copyOf(ids);
                }
                case "O" -> {
                    flush(orders, acc, src, patientIds, results);
                    results = new ArrayList<>();
                    String spec = comps(at(f, 2), comp)[0], inst = comps(at(f, 3), comp)[0];
                    if (!spec.isBlank()) { acc = unesc(spec, fd, rep, comp, esc); src = "O.3"; }
                    else if (!inst.isBlank()) { acc = unesc(inst, fd, rep, comp, esc); src = "O.4"; }
                    else { acc = null; src = null; }
                }
                case "R" -> {
                    if (results == null) throw new InterfaceParseException("R record " + (i + 1) + " has no preceding O record");
                    if (++n > MAX_RESULTS) throw new InterfaceParseException("more than " + MAX_RESULTS + " R records");
                    String[] t = comps(at(f, 2), comp);
                    String code = t.length > 3 && !t[3].isBlank() ? t[3] : t.length > 0 && !t[0].isBlank() ? t[0] : t.length > 1 ? t[1] : "";
                    if (code.isBlank()) throw new InterfaceParseException("R.3 universal test ID is required (record " + (i + 1) + ")");
                    String flag = at(f, 6).isBlank() ? null : unesc(split(at(f, 6), rep)[0], fd, rep, comp, esc);
                    String status = at(f, 8).isBlank() ? null : at(f, 8).trim();
                    results.add(new ParsedLabMessage.Result(unesc(code, fd, rep, comp, esc), null, unesc(code, fd, rep, comp, esc), "ST", unesc(at(f, 3), fd, rep, comp, esc), unesc(at(f, 4), fd, rep, comp, esc),
                            unesc(at(f, 5), fd, rep, comp, esc), flag, status, ts(at(f, 12))));   // R.4 value, R.5 units, R.6 ranges, R.7 flags, R.9 status, R.13 completed
                }
                case "H" -> throw new InterfaceParseException("a second header record (record " + (i + 1) + "): one message per call");
                default -> { }      // C comment, M manufacturer, S scientific, Q request, L terminator
            }
        }
        flush(orders, acc, src, patientIds, results);
        if (n == 0) throw new InterfaceParseException("an ASTM result message needs at least one R record");
        return new ParsedLabMessage(ParsedLabMessage.ASTM, version, control, sender, orders);
    }

    private static void flush(List<ParsedLabMessage.Order> orders, String acc, String src, List<String> pids, List<ParsedLabMessage.Result> results) {
        if (results != null && !results.isEmpty()) orders.add(new ParsedLabMessage.Order(acc, src, pids, List.copyOf(results)));
        if (results != null) results.clear();
    }

    /** E1381 / LIS01-A2 frames: STX FN text (ETX|ETB) C1 C2 CR LF. Verifies every checksum; returns the concatenated text. */
    static String unframe(String raw) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while ((i = raw.indexOf('\u0002', i)) >= 0) {
            int end = -1;
            for (int k = i + 1; k < raw.length(); k++) if (raw.charAt(k) == '\u0003' || raw.charAt(k) == '\u0017') { end = k; break; }
            if (end < 0 || end + 3 > raw.length()) throw new InterfaceParseException("incomplete E1381 frame");
            int sum = 0;
            for (int k = i + 1; k <= end; k++) sum += raw.charAt(k);
            String expect = String.format("%02X", sum & 0xFF);
            String got = raw.substring(end + 1, end + 3).toUpperCase();
            if (!expect.equals(got)) throw new InterfaceParseException("E1381 frame checksum mismatch (expected " + expect + ")");
            String body = raw.substring(i + 2, end);        // skip STX and the one-digit frame number
            out.append(body);
            i = end + 3;
        }
        return out.toString();
    }

    private static Instant ts(String v) {
        if (v == null || v.length() < 8) return null;
        try {
            String s = v.trim();
            if (s.length() < 8 || s.length() > 14 || s.length() % 2 != 0) return null;
            return LocalDateTime.parse((s + "00000000000000").substring(0, 14), DT).toInstant(ZoneOffset.UTC);
        } catch (RuntimeException e) { return null; }
    }

    private static String unesc(String s, char fd, char rep, char comp, char esc) {
        if (s == null || s.indexOf(esc) < 0) return s == null ? "" : s;
        StringBuilder o = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            int end = c == esc ? s.indexOf(esc, i + 1) : -1;
            if (c != esc || end < 0) { o.append(c); i++; continue; }
            switch (s.substring(i + 1, end)) {   // E1394 escape sequences: &F& field, &S& component, &R& repeat, &E& escape
                case "F" -> o.append(fd);
                case "S" -> o.append(comp);
                case "R" -> o.append(rep);
                case "E" -> o.append(esc);
                default -> { }
            }
            i = end + 1;
        }
        return o.toString();
    }

    private static String at(String[] f, int idx) { return idx < f.length ? f[idx] : ""; }
    private static String[] comps(String f, char sep) { return split(f, sep); }
    private static String[] split(String s, char sep) { return s == null ? new String[] {""} : s.split(Pattern.quote(String.valueOf(sep)), -1); }
}
