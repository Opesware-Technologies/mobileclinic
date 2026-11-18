package com.opeshealth.governance.application.correctionalhealth;

import com.opeshealth.governance.domain.correctionalhealth.CorrectionalHealth.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the Correctional Sick-Call Requests table. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface CorrectionalHealthRepository {
    record Page(List<Rec> items, String nextCursor) {}

    void insert(String tenant, Rec r);
    Optional<Rec> find(String tenant, String id, boolean forUpdate);
    boolean update(String tenant, Rec next, long expectedVersion);
    Page page(String tenant, Status status, Set<String> facilities, String cursor, int limit);
    /** True when a record of the tenant already carries all these key values. */
    boolean exists(String tenant, java.util.Map<String, String> match);
    /** Records in one of {@code statuses} whose date column {@code dateKey} is on or before {@code asOf}. */
    List<Rec> dueOn(String tenant, String dateKey, List<Status> statuses, LocalDate asOf, Set<String> facilities, int limit);
}
