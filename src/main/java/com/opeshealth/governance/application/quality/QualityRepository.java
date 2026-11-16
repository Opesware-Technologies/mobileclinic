package com.opeshealth.governance.application.quality;

import com.opeshealth.governance.domain.quality.Quality.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the quality tables. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface QualityRepository {
    record Page(List<Incident> items, String nextCursor) {}

    List<SeverityLevel> severityLevels(String tenant);
    Optional<SeverityLevel> severityLevel(String tenant, String code, boolean forUpdate);
    void insertSeverityLevel(String tenant, SeverityLevel l);
    boolean updateSeverityLevel(String tenant, SeverityLevel next, long expectedVersion);
    void insertSeverityHistory(String tenant, SeverityLevel l);

    void insertIncident(String tenant, Incident i);
    Optional<Incident> findIncident(String tenant, String id, boolean forUpdate);
    boolean updateIncident(String tenant, Incident next, long expectedVersion);
    Page pageIncidents(String tenant, Status status, Type type, Set<String> facilities, String cursor, int limit);

    Optional<Rca> findRca(String tenant, String incidentId);
    void upsertRca(String tenant, Rca r);

    void insertCapa(String tenant, Capa c);
    Optional<Capa> findCapa(String tenant, String id, boolean forUpdate);
    boolean updateCapa(String tenant, Capa next, long expectedVersion);
    List<Capa> capas(String tenant, String incidentId);
    int unfinishedCapas(String tenant, String incidentId);
}
