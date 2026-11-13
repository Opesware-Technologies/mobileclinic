package com.opeshealth.platform.application;

import java.util.Optional;

/** Tenant-keyed object storage. Keys are always prefixed tenants/{tenantId}/ ; callers cannot escape it. */
public interface ObjectStoragePort {
    void put(String tenantId, String key, byte[] content, String contentType);

    Optional<byte[]> get(String tenantId, String key);

    void delete(String tenantId, String key);

    /** Validates ids/keys and builds the physical key. Rejects traversal and empty segments. */
    static String physicalKey(String tenantId, String key) {
        if (tenantId == null || !tenantId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("invalid tenantId");
        }
        if (key == null || key.isEmpty() || key.startsWith("/") || key.contains("\\") || key.contains("//")) {
            throw new IllegalArgumentException("invalid key");
        }
        for (String seg : key.split("/")) {
            if (seg.equals("..") || seg.equals(".") || seg.isEmpty()) throw new IllegalArgumentException("invalid key");
        }
        return "tenants/" + tenantId + "/" + key;
    }
}
