package com.opeshealth.governance.application.policy;

import com.opeshealth.governance.domain.policy.Policy.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Port of the policy tables. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface PolicyRepository {
    record Page(List<Document> items, String nextCursor) {}

    void insert(String tenant, Document d);
    Optional<Document> find(String tenant, String id, boolean forUpdate);
    boolean update(String tenant, Document next, long expectedVersion);
    Page page(String tenant, Status status, String cursor, int limit);
    List<Document> reviewDue(String tenant, LocalDate asOf, int limit);
    /** @return true when the receipt was new, false when this staff member already acknowledged this version. */
    boolean insertReceipt(String tenant, Receipt r);
    List<Receipt> receipts(String tenant, String policyId, int docVersion, int limit);
    int countReceipts(String tenant, String policyId, int docVersion);
}
