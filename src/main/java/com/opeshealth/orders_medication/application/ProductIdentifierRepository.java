package com.opeshealth.orders_medication.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** C-14: product barcodes and drug codes (ATC / SNOMED) of stock items. Runs inside the caller's tenant-scoped transaction. */
public interface ProductIdentifierRepository {
    record Identifier(String id, String facilityId, String itemName, String kind, String value, String createdBy, Instant createdAt) {}

    void insert(String tenantId, Identifier i);

    /** The product a barcode names, within the given facilities. */
    Optional<Identifier> findBarcode(String tenantId, Set<String> facilityScope, String barcode);

    /** Every identifier of one item (facility + name, case-insensitive). */
    List<Identifier> forItem(String tenantId, String facilityId, String itemName);

    Optional<Identifier> find(String tenantId, String facilityId, String itemName, String kind, String value);
}
