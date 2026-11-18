package com.opeshealth.clinical_photography.application;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Object storage port. The database never holds media bytes: it holds a key. Real adapters (S3 SigV4 query-string presigning, GCS V4 signed URLs) implement
 * the same three operations; a deployment supplies one. {@link #head} must report the object's SHA-256 (S3 additional checksum / GCS custom metadata) so integrity
 * can be verified without the application ever reading the bytes.
 */
public interface StoragePort {
    record SignedUrl(String url, String method, Instant expiresAt) {}
    record ObjectInfo(long sizeBytes, String sha256Hex) {}

    SignedUrl signUpload(String key, String contentType, long sizeBytes, Duration ttl);

    SignedUrl signDownload(String key, Duration ttl);

    Optional<ObjectInfo> head(String key);
}
