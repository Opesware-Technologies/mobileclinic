package com.opeshealth.governance.application.him;

import com.opeshealth.governance.domain.him.Him.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the health-information tables. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface HimRepository {
    record Page(List<Chart> items, String nextCursor) {}

    List<Rule> rules(String tenant);
    Optional<Rule> rule(String tenant, String recordClass, boolean forUpdate);
    void insertRule(String tenant, Rule r);
    boolean updateRule(String tenant, Rule next, long expectedVersion);
    void insertRuleHistory(String tenant, Rule r);

    void insertChart(String tenant, Chart c);
    Optional<Chart> findChart(String tenant, String id, boolean forUpdate);
    boolean updateChart(String tenant, Chart next, long expectedVersion);
    Page pageCharts(String tenant, Status status, Set<String> facilities, String cursor, int limit);
    List<Chart> destructionDue(String tenant, LocalDate asOf, Set<String> facilities, int limit);
    void insertMovement(String tenant, Movement m);
    List<Movement> movements(String tenant, String chartId);
}
