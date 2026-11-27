package com.opeshealth.platform.application.push;

import java.time.Instant;
import java.util.List;

/**
 * Port: the business facts that produce staff notifications, read after a per-source position. Implementations resolve recipients (actor ids) from the
 * record itself (ordering clinician, assignee) or from the staff directory (active membership at the facility + currently granted role). Only ids, a
 * category and a generic message key leave it.
 */
public interface NotificationSources {
    List<String> SOURCES = List.of("lab_result", "imaging_result", "inbox_task", "referral", "payroll", "emar_overdue", "emar_offline_review", "early_warning",
            "shift_roster", "shift_swap", "time_off", "shift_reminder", "clock_in_reminder", "license_expiry", "audit_chain", "break_glass");

    record Signal(String dedupeKey, String category, String messageKey, String refType, String refId, String facilityId, List<String> recipients) {}
    /** One source item at (at, id) and the signals it produced (possibly none). */
    record Item(Instant at, String id, List<Signal> signals) {}

    List<Item> after(String tenantId, String source, Instant afterAt, String afterId, int limit, Instant now);
}
