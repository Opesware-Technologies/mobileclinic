package com.opeshealth.platform.infrastructure.storage;

import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.opeshealth.platform.application.ObjectStoragePort;
import java.util.Optional;

/** Google Cloud Storage adapter; bucket injected (Terraform-managed). */
public class GcsObjectStorage implements ObjectStoragePort {
    private final Storage storage;
    private final String bucket;

    public GcsObjectStorage(Storage storage, String bucket) {
        this.storage = storage;
        this.bucket = bucket;
    }

    @Override
    public void put(String tenantId, String key, byte[] content, String contentType) {
        BlobInfo info = BlobInfo.newBuilder(BlobId.of(bucket, ObjectStoragePort.physicalKey(tenantId, key)))
                .setContentType(contentType).build();
        storage.create(info, content);
    }

    @Override
    public Optional<byte[]> get(String tenantId, String key) {
        byte[] b;
        try {
            b = storage.readAllBytes(BlobId.of(bucket, ObjectStoragePort.physicalKey(tenantId, key)));
        } catch (com.google.cloud.storage.StorageException e) {
            if (e.getCode() == 404) return Optional.empty();
            throw e;
        }
        return Optional.ofNullable(b);
    }

    @Override
    public void delete(String tenantId, String key) {
        storage.delete(BlobId.of(bucket, ObjectStoragePort.physicalKey(tenantId, key)));
    }
}
