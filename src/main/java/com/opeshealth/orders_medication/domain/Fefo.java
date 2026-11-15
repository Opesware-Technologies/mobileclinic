package com.opeshealth.orders_medication.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * First-expired-first-out lot selection (owner answers Q-C8). Pure: no I/O. The recommended lot is the usable lot of the item with the earliest expiry date that still has stock
 * (ties broken by batch number then id so the choice is deterministic). Expired, quarantined and recalled lots are never candidates.
 */
public final class Fefo {
    private Fefo() {}

    /** Usable lots with stock, earliest expiry first. */
    public static List<StockLot> order(List<StockLot> lots, LocalDate today) {
        return lots.stream().filter(l -> l.isUsableOn(today) && l.onHand() > 0)
                .sorted(Comparator.comparing(StockLot::expiryDate).thenComparing(StockLot::batchNumber).thenComparing(StockLot::id)).toList();
    }

    public static Optional<StockLot> recommended(List<StockLot> lots, LocalDate today) { return order(lots, today).stream().findFirst(); }
}
