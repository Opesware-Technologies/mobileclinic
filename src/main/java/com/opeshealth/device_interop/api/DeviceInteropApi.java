package com.opeshealth.device_interop.api;

import com.opeshealth.device_interop.application.DeviceInteropException;
import com.opeshealth.device_interop.application.DeviceInteropException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Shared gate: verified tenant context, flag {@code api.device_interop} (default OFF => 404), THEN the role, THEN the body (bodies arrive as raw text and are read only after both). */
abstract class DeviceInteropApi {
    static final String FLAG = "api.device_interop";
    static final JsonMapper JSON = JsonMapper.builder().build();
    private final TenantFeatureFlags flags;

    DeviceInteropApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new DeviceInteropException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static TenantContext role(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new DeviceInteropException(Kind.FORBIDDEN, "role not permitted");
        return ctx;
    }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new DeviceInteropException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new DeviceInteropException(Kind.INVALID, "If-Match header (record version) is required");
        try { return Long.parseLong(ifMatch.replace("\"", "").replace("W/", "").trim()); } catch (NumberFormatException e) { throw new DeviceInteropException(Kind.INVALID, "invalid If-Match"); }
    }

    static JsonNode object(String raw) {
        JsonNode b;
        try { b = raw == null || raw.isBlank() ? null : JSON.readTree(raw); } catch (tools.jackson.core.JacksonException e) { throw new DeviceInteropException(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new DeviceInteropException(Kind.INVALID, "request body must be a JSON object");
        return b;
    }

    static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new DeviceInteropException(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    static Integer integer(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isIntegralNumber()) throw new DeviceInteropException(Kind.INVALID, f + " must be an integer");
        return n.asInt();
    }

    static Instant instant(String v, String f) {
        if (v == null) return null;
        try { return Instant.parse(v); } catch (DateTimeParseException e) { throw new DeviceInteropException(Kind.INVALID, "invalid " + f); }
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }
}
