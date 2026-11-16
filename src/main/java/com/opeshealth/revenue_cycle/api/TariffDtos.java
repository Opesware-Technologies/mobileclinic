package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.domain.Tariffs.*;
import java.util.List;

/** Wire format of the tariff price list and journal (OpenAPI in openapi/opes-v1.json). Whole XAF integers; enumerations lower-case. */
public final class TariffDtos {
    private TariffDtos() {}

    public record TariffRequest(String category, String minsanteTariffCode, String name, long standardPriceXaf, int cnpsCoPayPercentage, long subsidizedPriceXaf, String ledgerAccountCode, String ledgerAccountName, boolean isTaxExempt) {}
    public record TariffUpdateRequest(long version, String name, Long standardPriceXaf, Integer cnpsCoPayPercentage, Long subsidizedPriceXaf, String ledgerAccountCode, String ledgerAccountName, Boolean isTaxExempt) {}
    public record TariffView(String id, String category, String minsanteTariffCode, String name, long standardPriceXaf, int cnpsCoPayPercentage, long subsidizedPriceXaf, String ledgerAccountCode, String ledgerAccountName,
                             boolean isTaxExempt, String lastModifiedAt, String lastModifiedBy, long version, String approvalId, String retiredAt) {}
    public record TariffChangeView(String id, String op, String tariffId, String tariffCode, Long baseVersion, java.util.Map<String, Object> proposed, String status, String proposedBy, String proposedAt,
                                   String decidedBy, String decidedAt, String decisionNote, String appliedTariffId) {}
    public record TariffChangePage(List<TariffChangeView> items, String nextCursor) {}
    public record DecisionRequest(String note) {}
    public record RetireRequest(String reason) {}
    public record TariffPage(List<TariffView> items, String nextCursor) {}

    public record JournalEntryRequest(String transactionType, String accountDebitCode, String accountDebitName, String accountCreditCode, String accountCreditName, long amountXaf, String referenceId, String description) {}
    public record JournalEntryView(String id, String entryDate, String voucherNumber, String transactionType, String accountDebitCode, String accountDebitName, String accountCreditCode, String accountCreditName,
                                   long amountXaf, String referenceId, String description, String recordedBy) {}
    public record JournalEntryPage(List<JournalEntryView> items, String nextCursor) {}

    public static TariffView view(TariffPrice t) {
        return new TariffView(t.id(), t.category().db(), t.tariffCode(), t.name(), t.standardPriceXaf(), t.cnpsCoPayPct(), t.subsidizedPriceXaf(), t.ledgerAccountCode(), t.ledgerAccountName(), t.taxExempt(),
                t.lastModifiedAt().toString(), t.lastModifiedByActor(), t.version(), t.approvalId(), t.retiredAt() == null ? null : t.retiredAt().toString());
    }

    public static TariffChangeView view(TariffChange c) {
        return new TariffChangeView(c.id(), c.op(), c.tariffId(), c.tariffCode(), c.baseVersion(), c.proposed(), c.status(), c.maker(), c.madeAt().toString(), c.checker(), c.decidedAt() == null ? null : c.decidedAt().toString(), c.decisionNote(), c.appliedRef());
    }

    public static JournalEntryView view(JournalEntry e) {
        return new JournalEntryView(e.id(), e.entryDate().toString(), e.voucherNumber(), e.type().db(), e.debitCode(), e.debitName(), e.creditCode(), e.creditName(), e.amountXaf(), e.referenceId(), e.description(), e.recordedByActor());
    }
}
