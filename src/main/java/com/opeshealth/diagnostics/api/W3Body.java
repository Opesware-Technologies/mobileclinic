package com.opeshealth.diagnostics.api;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads request bodies that arrive as raw text AFTER the role gate, so a wrong role gets 403 whatever it sends (malformed JSON included). */
final class W3Body {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private W3Body() {}

    static JsonNode body(String raw) {
        if (raw == null || raw.isBlank()) throw new DiagnosticsException(Kind.INVALID, "a JSON body is required");
        try {
            JsonNode n = JSON.readTree(raw);
            if (n == null || !n.isObject()) throw new DiagnosticsException(Kind.INVALID, "the body must be a JSON object");
            return n;
        } catch (DiagnosticsException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DiagnosticsException(Kind.INVALID, "malformed JSON");
        }
    }

    static String text(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new DiagnosticsException(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    static Boolean bool(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isBoolean()) throw new DiagnosticsException(Kind.INVALID, f + " must be true or false");
        return n.asBoolean();
    }

    static Integer integer(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isIntegralNumber() || !n.canConvertToInt()) throw new DiagnosticsException(Kind.INVALID, f + " must be an integer");
        return n.asInt();
    }

    static BigDecimal decimal(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isNumber()) throw new DiagnosticsException(Kind.INVALID, f + " must be a number");
        return n.decimalValue();
    }

    static Instant instant(JsonNode b, String f) {
        String t = text(b, f);
        if (t == null) return null;
        try { return Instant.parse(t); } catch (DateTimeParseException e) { throw new DiagnosticsException(Kind.INVALID, f + " must be an ISO-8601 instant"); }
    }

    /** If-Match: the current version, bare or quoted. Required on every write that changes an existing record. */
    static long ifMatch(String header) {
        if (header == null || header.isBlank()) throw new DiagnosticsException(Kind.INVALID, "If-Match header (the current version) is required");
        try { return Long.parseLong(header.trim().replace("\"", "")); } catch (NumberFormatException e) { throw new DiagnosticsException(Kind.INVALID, "If-Match must be the version number"); }
    }
}
