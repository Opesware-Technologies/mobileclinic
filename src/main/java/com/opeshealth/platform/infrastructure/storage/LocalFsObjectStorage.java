package com.opeshealth.platform.infrastructure.storage;

import com.opeshealth.platform.application.ObjectStoragePort;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.Optional;

/** Local filesystem fallback (tests / offline dev). */
public class LocalFsObjectStorage implements ObjectStoragePort {
    private final Path root;

    public LocalFsObjectStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    private Path resolve(String tenantId, String key) {
        Path p = root.resolve(ObjectStoragePort.physicalKey(tenantId, key)).normalize();
        if (!p.startsWith(root)) throw new IllegalArgumentException("invalid key");
        return p;
    }

    @Override
    public void put(String tenantId, String key, byte[] content, String contentType) {
        try {
            Path p = resolve(tenantId, key);
            Files.createDirectories(p.getParent());
            Files.write(p, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Optional<byte[]> get(String tenantId, String key) {
        try {
            Path p = resolve(tenantId, key);
            return Files.exists(p) ? Optional.of(Files.readAllBytes(p)) : Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(String tenantId, String key) {
        try {
            Files.deleteIfExists(resolve(tenantId, key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
