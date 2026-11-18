package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.EngagementRepository.Page;
import com.opeshealth.patient_engagement.domain.SecureComms.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction. */
public interface SecureCommsRepository {
    void insertOnCall(String t, OnCall o);
    Optional<OnCall> findOnCall(String t, String id);
    boolean retireOnCall(String t, String id, String by, Instant at);
    List<OnCall> onCallAt(String t, Instant at, String roleLabel, Set<String> facilityScope);

    void insertThread(String t, CommThread th, List<Member> members, Instant at);
    Optional<CommThread> findThread(String t, String id);
    List<Member> members(String t, String threadId);
    boolean closeThread(String t, String id, int version, String by, Instant at);
    Page<CommThread> threads(String t, String actorId, boolean all, Set<String> facilityScope, String cursor, int limit);

    void insertEscalation(String t, Escalation e);
    Optional<Escalation> findEscalation(String t, String id);
    boolean acknowledge(String t, String id, int version, String by, Instant at, String note);
    Page<Escalation> escalations(String t, Boolean acknowledged, String pagedActor, Set<String> facilityScope, String cursor, int limit);
}
