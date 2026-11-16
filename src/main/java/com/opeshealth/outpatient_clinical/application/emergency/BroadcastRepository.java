package com.opeshealth.outpatient_clinical.application.emergency;

import com.opeshealth.outpatient_clinical.domain.emergency.Broadcast.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the emergency broadcast tables. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface BroadcastRepository {
    record Page(List<Header> items, String nextCursor) {}

    Optional<Template> template(String tenant, Code code, boolean forUpdate);
    List<Template> templates(String tenant);
    void insertTemplate(String tenant, Template t);
    boolean updateTemplate(String tenant, Template next, long expectedVersion);

    void insert(String tenant, Header h, List<Item> items, Ack initiator);
    Optional<Header> find(String tenant, String id, boolean forUpdate);
    boolean update(String tenant, Header next, long expectedVersion);
    Page page(String tenant, Status status, Set<String> facilities, String cursor, int limit);
    List<Ack> acks(String tenant, String id);
    List<Item> items(String tenant, String id);
    /** Inserts the acknowledgement unless this actor already acknowledged; returns whether a row was inserted. */
    boolean addAck(String tenant, String id, Ack a);
    boolean setItem(String tenant, String id, String itemId, boolean checked, String by, Instant at);
}
