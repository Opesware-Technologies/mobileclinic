package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.domain.Gateways.*;
import java.util.List;
import java.util.Optional;

/** Port for gateway configuration and the append-only gateway log; every method runs inside the service's tenant-scoped transaction. */
public interface GatewayRepository {
    record LogPage(List<Log> items, String nextCursor) {}

    void insert(String tenantId, Gateway g);
    Optional<Gateway> find(String tenantId, String id, boolean forUpdate);
    Optional<Gateway> findByProviderEnvironment(String tenantId, String provider, String environment);
    boolean save(String tenantId, Gateway before, Gateway after);
    List<Gateway> list(String tenantId);

    void insertLog(String tenantId, Log l);
    Optional<Log> findLog(String tenantId, String id);
    /** Newest first; cursor is the last seq returned. */
    LogPage listLogs(String tenantId, String provider, String cursor, int limit);
}
