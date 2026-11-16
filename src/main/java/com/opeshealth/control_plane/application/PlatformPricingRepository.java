package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.domain.PlatformPricing.Price;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Port over the platform price catalogue (V34800). Same rule as {@link ControlPlaneRepository}: every call must run in a transaction that bindActor has marked with the
 * verified platform actor, otherwise the database refuses it. All tables are insert-only.
 */
public interface PlatformPricingRepository {
    /** A stored version of a price ({@code tenantId} null = catalogue). */
    record PriceRow(long id, Price price, Instant createdAt, String createdBy) {}

    /** What a tenant uses; {@code quantity} 0 ends the use from {@code effectiveFrom}. */
    record ItemUseRow(long id, String tenantId, String kind, String code, long quantity, LocalDate effectiveFrom, String note, Instant createdAt, String createdBy) {}

    /** Every catalogue version, ordered by kind, code, effective date. */
    List<PriceRow> catalogue();

    /** Every override version of one tenant, or of all tenants when {@code tenantId} is null. */
    List<PriceRow> overrides(String tenantId);

    /** @throws ControlPlaneRepository.DuplicateException when the item already has a version with this effective date */
    long addCatalogue(Price p, long approvalId);

    /** @throws ControlPlaneRepository.DuplicateException same item, tenant and effective date; @throws ControlPlaneRepository.UnknownReferenceException unknown tenant */
    long addOverride(Price p, long approvalId);

    List<ItemUseRow> itemUses(String tenantId);

    /** @throws ControlPlaneRepository.DuplicateException same tenant, item and effective date; @throws ControlPlaneRepository.UnknownReferenceException unknown tenant */
    long addItemUse(String tenantId, String kind, String code, long quantity, LocalDate effectiveFrom, String note);
}
